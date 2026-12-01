package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.ConflictException;
import com.rayvolt.backend.model.*;
import org.springframework.stereotype.Service;
import java.util.concurrent.CompletionException;

@Service
public class TripStartService {
    private final TripStartTransaction transaction;
    private final CommandService commands;

    public TripStartService(TripStartTransaction transaction, CommandService commands) {
        this.transaction = transaction;
        this.commands = commands;
    }

    public Trip start(Long riderId, Long scooterId) {
        Trip trip = transaction.prepare(riderId, scooterId);
        CommandReply reply;
        try {
            reply = commands.send(scooterId, ScooterCommand.UNLOCK).join();
        } catch (CompletionException exception) {
            throw new ConflictException("Unlock confirmation is delayed. Check your active trip before trying again.");
        }
        if (!scooterId.equals(reply.scooterId()) || reply.command() != ScooterCommand.UNLOCK) {
            throw new ConflictException("Unlock confirmation did not match this scooter. Check your active trip.");
        }
        if (reply.rejected()) {
            transaction.reject(trip.getId(), reply.reason());
            throw new ConflictException("Scooter rejected the unlock: " + reply.reason());
        }
        return transaction.confirm(trip.getId());
    }
}
