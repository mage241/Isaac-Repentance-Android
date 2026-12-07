package com.mage.isaacnative.core;

/** Gives the game access to .anm2 files by path relative to the gfx folder (lowercase, forward slashes). */
public interface Loader {
    Anm2 anm2(String path) throws Exception;
}
