package io.github.mangi.eta.agent.model;
import io.github.mangi.eta.agent.model.IGgufEngine;

interface IGgufHost {
    int pid();
    IGgufEngine openSession();
}
