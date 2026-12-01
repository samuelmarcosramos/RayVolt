package com.rayvolt.backend.service;

import com.rayvolt.backend.model.CommandReply;
import com.rayvolt.backend.model.Hub;
import com.rayvolt.backend.model.ScooterCommand;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import java.util.List;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

@Component
@ConditionalOnProperty(name = "rayvolt.mqtt.enabled", havingValue = "false")
public class StubScooterGateway implements ScooterGateway {
    private Consumer<CommandReply> listener;
    private final AtomicReference<String> unlockRejection = new AtomicReference<>();

    public void rejectNextUnlock(String reason) { unlockRejection.set(reason); }
    @Override
    public void publishHubs(List<Hub> hubs) {
    }

    @Override
    public void registerScooter(Long scooterId, Long hubId) {
    }

    @Override
    public void retireScooter(Long scooterId, Long hubId) {
    }

    @Override
    public void onConnected(Runnable action) {
    }

    @Override
    public void sendCommand(Long scooterId, String commandId, ScooterCommand command) {
        String reason = command == ScooterCommand.UNLOCK ? unlockRejection.getAndSet(null) : null;
        if (listener != null) listener.accept(new CommandReply(scooterId, Instant.EPOCH, commandId, command,
                reason == null ? CommandReply.Status.COMPLETED : CommandReply.Status.REJECTED, reason));
    }

    @Override
    public void onReply(Consumer<CommandReply> listener) { this.listener = listener; }
}
