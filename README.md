# Fintech Ledger & Transfer Engine

A production-grade, double-entry payment ledger and fund-transfer microservice built with **Java**, **Spring Boot 3**, **PostgreSQL**, **Redis**, and **Apache Kafka**. Engineered for strict financial auditability, deadlock-free concurrency, idempotent retries, and reliable event-driven delivery.

---

## Key Architectural Highlights

* **Double-Entry Bookkeeping:** Every transfer generates immutable `DEBIT` and `CREDIT` entries alongside account balance updates within a single ACID transaction, ensuring full auditability and zero silent balance drift.
* **Deadlock-Free Pessimistic Locking:** Acquires row-level database locks (`SELECT ... FOR UPDATE`) in deterministic UUID lexicographical order (`min(sourceId, targetId)` first), preventing circular wait deadlocks during simultaneous bidirectional transfers (`A ↔ B`).
* **Strict Payload-Aware Idempotency:** Enforces an `Idempotency-Key` header on all transfer mutations. Computes a **SHA-256** digest of the request payload—returning the cached response on safe retries (`200 OK`) and rejecting key reuse with modified payloads (`409 Conflict`).
* **Transactional Outbox Pattern:** Persists domain events into an `outbox_events` table inside the same local database transaction as the ledger mutation. A scheduled relay publishes pending events to Kafka (`ledger.transfers.completed`) with synchronous broker acknowledgment (`acks=all`), exponential retry tracking, and Dead Letter Queue (`ledger.transfers.dlq`) routing.
* **Exact Integer Money Representation:** Stores all monetary amounts in smallest currency units (`BIGINT` paise) to avoid IEEE 754 floating-point rounding anomalies.
* **Schema Evolution with Flyway:** Version-controlled database migrations (`V1`, `V2`, ...) ensure reproducible schema state across environments.

---

## System Architecture

```mermaid
flowchart LR
    Client([Client / API Consumer]) -->|POST /api/v1/transfers + Idempotency-Key| API[Spring Boot REST API]
    API --> Idem[Idempotency & SHA-256 Guard]
    Idem --> Lock[Ordered Pessimistic Locking]
    
    subgraph PostgreSQL [PostgreSQL - Single ACID Transaction]
        Accounts[(accounts)]
        Ledger[(ledger_entries)]
        Outbox[(outbox_events)]
        IdemTable[(idempotency_records)]
    end

    Lock --> Accounts
    Lock --> Ledger
    Lock --> Outbox
    Idem --> IdemTable

    Relay[Outbox Publisher Worker] -->|Polls PENDING| Outbox
    Relay -->|acks=all| Kafka[(Apache Kafka\nledger.transfers.completed)]
    Relay -->|Max Retries Exceeded| DLQ[(Kafka DLQ\nledger.transfers.dlq)]
