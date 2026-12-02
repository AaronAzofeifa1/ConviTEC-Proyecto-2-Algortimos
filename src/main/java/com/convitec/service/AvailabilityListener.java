package com.convitec.service;

import com.convitec.model.Availability;

/**
 * Receives every change in the available quantity of a local product.
 * It is called while the inventory is locked, so implementations must be
 * quick and must not call back into the inventory: for example, they should
 * only put the notice in a queue that the messaging layer sends later.
 */
public interface AvailabilityListener {

    void onAvailabilityChanged(Availability availability);
}
