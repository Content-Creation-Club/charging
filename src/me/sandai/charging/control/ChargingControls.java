// Copyright (C) 2026 YorokobiMaster
// SPDX-License-Identifier: Apache-2.0

package me.sandai.charging.control;

import java.io.IOException;
import java.util.EnumSet;
import java.util.function.BooleanSupplier;

public final class ChargingControls {
    interface Paths {
        final class NotApplied extends IOException {
            NotApplied(String message) { super(message); }
        }

        String read(String path) throws IOException;
        int write(String path, int value) throws IOException;
    }

    private static final String SMART = "smart_chg";
    private final Paths paths;

    ChargingControls(Paths paths) {
        this.paths = paths;
    }

    public enum Vote {
        BYPASS(1 << 10, 0),
        LIMIT_80(1 << 4, 80);

        private final int selector;
        private final int value;

        Vote(int selector, int value) {
            this.selector = selector;
            this.value = value;
        }

        // Bit 0 enables exactly one selector. Never send a readback mask as a command.
        private int command(boolean enable) {
            return enable ? (value << 16) | selector | 1 : selector;
        }

        private boolean requested(int mask) {
            return (mask & selector) != 0;
        }
    }

    /** The controller reports votes, not whether it is currently limiting current. */
    public EnumSet<Vote> requestedVotes() throws IOException {
        int mask = read(SMART);
        EnumSet<Vote> votes = EnumSet.noneOf(Vote.class);
        for (Vote vote : Vote.values()) {
            if (vote.requested(mask)) votes.add(vote);
        }
        return votes;
    }

    public void setVote(Vote vote, boolean enable) throws IOException {
        write(SMART, vote.command(enable));
        int status = read(SMART);
        if (vote.requested(status) != enable) {
            throw new Paths.NotApplied("Unconfirmed charge vote: " + vote);
        }
        // Bit 0 reports rejection of the last command, not the state of the votes.
        if ((status & 1) != 0) throw new IOException("Rejected charge vote: " + vote);
    }

    /** Restore a changed vote from the controller's previous state, not a stale UI value. */
    public void setAndSaveVote(Vote vote, boolean enable, BooleanSupplier save) throws IOException {
        boolean previous = vote.requested(read(SMART));
        boolean confirmed = false;
        try {
            // The limit bit alone cannot confirm the programmed threshold.
            if (previous != enable || (enable && vote == Vote.LIMIT_80)) setVote(vote, enable);
            confirmed = true;
            if (!save.getAsBoolean()) throw new IOException("Cannot save " + vote);
        } catch (IOException | RuntimeException failure) {
            if (previous == enable || failure instanceof Paths.NotApplied) throw failure;
            try {
                // A lost reply can follow a successful write. Check before compensating.
                if (confirmed || vote.requested(read(SMART)) != previous) {
                    setVote(vote, previous);
                }
            } catch (IOException | RuntimeException rollback) {
                failure.addSuppressed(rollback);
            }
            throw failure;
        }
    }

    public int read(String path) throws IOException {
        String raw = paths.read(path);
        String value = raw == null ? "" : raw.trim();
        try {
            if (value.matches("[0-9]+")) return Integer.parseInt(value);
            if (value.matches("0[xX][0-9a-fA-F]+")) return Integer.parseInt(value.substring(2), 16);
        } catch (NumberFormatException e) {
            throw new IOException("Out of range: " + path + "=" + raw, e);
        }
        throw new IOException("Invalid " + path + ": " + raw);
    }

    public boolean isEnabled(String path) throws IOException {
        int state = read(path);
        if (state > 1) throw new IOException("Invalid switch: " + path + "=" + state);
        return state == 1;
    }

    public void setEnabled(String path, boolean enable) throws IOException {
        write(path, enable ? 1 : 0);
        if (isEnabled(path) != enable) throw new IOException("Unconfirmed switch: " + path);
    }

    private void write(String path, int value) throws IOException {
        int status = paths.write(path, value);
        if (status < 0) throw new IOException("Cannot write " + path + ": " + status);
    }
}
