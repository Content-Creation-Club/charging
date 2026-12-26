// Copyright (C) 2026 YorokobiMaster
// SPDX-License-Identifier: Apache-2.0

package me.sandai.charging.control;

import java.io.IOException;
import java.util.EnumSet;
import java.util.function.BooleanSupplier;

public final class ChargingControls {
    interface Paths {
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

        // A command selects one mode. Bit 0 enables it; on read it is a global error flag.
        private int command(boolean enable) {
            return enable ? (value << 16) | selector | 1 : selector;
        }
    }

    /** The controller reports votes, not whether it is currently limiting current. */
    public EnumSet<Vote> requestedVotes() throws IOException {
        int mask = read(SMART);
        EnumSet<Vote> votes = EnumSet.noneOf(Vote.class);
        for (Vote vote : Vote.values()) {
            if ((mask & vote.selector) != 0) votes.add(vote);
        }
        return votes;
    }

    public void setVote(Vote vote, boolean enable) throws IOException {
        write(SMART, vote.command(enable));
    }

    /** A failed save leaves the live request in effect. */
    public void setAndSaveVote(Vote vote, boolean enable, BooleanSupplier save) throws IOException {
        setVote(vote, enable);
        if (!save.getAsBoolean()) throw new IOException("Cannot save " + vote);
    }

    public int read(String path) throws IOException {
        try {
            return Integer.parseUnsignedInt(paths.read(path));
        } catch (NumberFormatException e) {
            throw new IOException("Cannot read " + path, e);
        }
    }

    public boolean isEnabled(String path) throws IOException {
        return read(path) == 1;
    }

    public void setEnabled(String path, boolean enable) throws IOException {
        write(path, enable ? 1 : 0);
    }

    private void write(String path, int value) throws IOException {
        int status = paths.write(path, value);
        if (status < 0) throw new IOException("Cannot write " + path + ": " + status);
    }
}
