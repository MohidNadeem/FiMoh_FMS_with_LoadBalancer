# 📁 FiMoh FMS - Distributed File Management System (FMS)

A **distributed, secure, and scalable File Management System** built using **Java**, **JavaFX**, **SQLite/MySQL**, and **Docker Compose**, featuring **file partitioning**, **file aggregation**, **load balancing**, and **host auto-scaling** via MQTT.

---

## Features

- 📦 **File Partitioning & Aggregation**
  - Large files are split into chunks
  - Chunks distributed across multiple File Servers
  - Files reconstructed transparently on access

- ⚖️ **Load Balancer**
  - Distributes client requests across servers
  - Prevents overload on a single File Server

- 📡 **Host Manager**
  - Tracks active File Servers
  - Publishes health status
  - Supports dynamic scaling

- 🔐 **Security**
  - AES-GCM encryption for file data
  - Secure checksum validation (CRC32)
  - Per-file metadata protection

- 🧵 **Concurrency Handling**
  - Thread-safe file access
  - Read/Write locking using `ReentrantReadWriteLock`

- 📴 **Offline-First Support**
  - Local SQLite database for caching
  - Sync service for remote updates

- 🐳 **Dockerized Architecture**
  - Multiple File Servers
  - Load Balancer
  - Aggregator
  - MQTT Broker
  - MySQL

---

## 🛠️ Tech Stack

| Layer | Technology |
|-----|-----------|
| Language | Java |
| UI | JavaFX |
| Database | SQLite (Local), MySQL (Remote) |
| Messaging | MQTT |
| Security | AES-GCM, CRC32 |
| Concurrency | Java Executor Services |
| Deployment | Docker & Docker Compose |
| Build Tool | Maven |

---
