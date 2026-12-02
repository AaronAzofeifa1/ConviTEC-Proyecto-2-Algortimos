package com.convitec.order;

/** Answers whether a vehicle leaving a branch can reach a destination (provided by the graph module). */
public interface RouteChecker {

    boolean routeExists(String originLocation, String destination);
}
