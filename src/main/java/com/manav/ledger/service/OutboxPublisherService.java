package com.manav.ledger.service;

import com.manav.ledger.entity.OutboxEvent;
import com.manav.ledger.enums.OutboxStatus;
import com.manav.ledger.repository.OutboxRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
@Slf4j
public class OutboxPublisherService {

    private static final String TOPIC_TRANSFERS = "ledger.transfers.completed";
    private static final String TOPIC_DLQ = "ledger.transfers.dlq";
    private static final int MAX_RETRIES = 3;

    private final OutboxRepository outboxRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;

    @Scheduled(fixedDelay = 3000)
    @Transactional
    public void publishPendingEvents() {
        List<OutboxEvent> pendingEvents = outboxRepository.findTop50ByStatusOrderByCreatedAtAsc(OutboxStatus.PENDING);
        if (pendingEvents.isEmpty()) {
            return;
        }

        for (OutboxEvent event : pendingEvents) {
            try {
                // Key = aggregateId (transactionId) ensures ordering per transaction
                kafkaTemplate.send(TOPIC_TRANSFERS, event.getAggregateId().toString(), event.getPayload())
                        .get(5, TimeUnit.SECONDS);

                event.setStatus(OutboxStatus.PROCESSED);
                event.setProcessedAt(Instant.now());
                log.info("Published outbox event {} to Kafka topic {}", event.getId(), TOPIC_TRANSFERS);

            } catch (Exception ex) {
                int retries = event.getRetryCount() + 1;
                event.setRetryCount(retries);
                log.error("Failed to publish outbox event {} (attempt {}/{}): {}", event.getId(), retries, MAX_RETRIES, ex.getMessage());

                if (retries >= MAX_RETRIES) {
                    event.setStatus(OutboxStatus.FAILED);
                    event.setProcessedAt(Instant.now());
                    sendToDlq(event);
                }
            }
            outboxRepository.save(event);
        }
    }

    private void sendToDlq(OutboxEvent event) {
        try {
            kafkaTemplate.send(TOPIC_DLQ, event.getAggregateId().toString(), event.getPayload())
                    .get(5, TimeUnit.SECONDS);
            log.warn("Moved failed outbox event {} to DLQ {}", event.getId(), TOPIC_DLQ);
        } catch (Exception dlqEx) {
            log.error("Failed to send event {} to DLQ: {}", event.getId(), dlqEx.getMessage());
        }
    }
}
