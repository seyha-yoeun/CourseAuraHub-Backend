package com.course_aura_hub.common.resilience;

import com.course_aura_hub.common.exception.ServiceUnavailableException;

/** An outside service failed repeatedly and its circuit is open: the call wasn't attempted (503). */
public class CircuitOpenException extends ServiceUnavailableException {

    private final String circuit;

    public CircuitOpenException(String circuit, String message) {
        super(message);
        this.circuit = circuit;
    }

    public String circuit() {
        return circuit;
    }
}
