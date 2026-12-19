package io.github.mangi.eta.agent.model;

interface IGgufEvents {
    boolean progress(int percent);
    boolean piece(in byte[] utf8);
}
