# 📁 FiMoh FMS - Distributed File Management System

A **distributed and scalable File Management System** built using **Java**, **JavaFX**, **SQLite/MySQL**, and **Docker Compose**, featuring **file partitioning**, **file aggregation**, **load balancing**, and **host auto-scaling** via MQTT.

---

## Features

- 📦 **File Partitioning & Aggregation (Code Available in the other repo named "FiMoh_FMS_Aggregator")** 
  - Large files are split into chunks
  - Chunks distributed across multiple File Servers
  - Files reconstructed transparently on access

- ⚖️ **Load Balancer (Code Available in the other repo named "FiMoh_FMS_Load_Balancer")**
  - Distributes client requests across servers
  - Prevents overload on a single File Server

- 📡 **Host Manager (Code Available in the other repo named "FiMoh_FMS_Host_Manager")**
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

## Snapshots

Just adding a few

<img width="550" height="500" alt="06 - Standard User Login" src="https://github.com/user-attachments/assets/7bfd5a74-371b-407f-a810-87489772d956" />
<img width="550" height="500" alt="07 - Standard Home" src="https://github.com/user-attachments/assets/94ed721f-e590-49cf-8dcd-0817ee54a123" />
<img width="550" height="500" alt="08 - View Shared File" src="https://github.com/user-attachments/assets/f23775ad-b980-43b0-b6be-6cdfb078665e" />




---
