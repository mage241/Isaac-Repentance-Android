package com.mage.isaacnative.core;

import java.io.File;

/** Gives the game access to .anm2 files by path relative to the gfx folder (lowercase, forward slashes). */
public interface Loader {
    Anm2 anm2(String path) throws Exception;

    /** Optional player-imported data file, relative to resources/. */
    default File resourceFile(String path) { return null; }
}
