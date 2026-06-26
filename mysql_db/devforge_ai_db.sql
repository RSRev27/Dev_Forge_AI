-- MySQL dump for DevForge AI
-- Database: devforge_ai
-- Intended for docker-compose MySQL bootstrap.

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

CREATE DATABASE IF NOT EXISTS `devforge_ai`
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_0900_ai_ci;

USE `devforge_ai`;

DROP TABLE IF EXISTS `worker_execution_history`;
DROP TABLE IF EXISTS `tasks`;
DROP TABLE IF EXISTS `worker_supported_models`;
DROP TABLE IF EXISTS `workers`;
DROP TABLE IF EXISTS `conversations`;
DROP TABLE IF EXISTS `app_users`;

CREATE TABLE `app_users` (
  `user_id` bigint NOT NULL AUTO_INCREMENT,
  `username` varchar(100) NOT NULL,
  `password_hash` varbinary(255) NOT NULL,
  `role` enum('ADMIN','OPERATOR','VIEWER') NOT NULL DEFAULT 'VIEWER',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`user_id`),
  UNIQUE KEY `uk_app_users_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `conversations` (
  `id` varchar(36) NOT NULL,
  `title` varchar(255) DEFAULT NULL,
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `workers` (
  `id` varchar(36) NOT NULL,
  `name` varchar(100) NOT NULL,
  `host` varchar(255) NOT NULL,
  `port` int NOT NULL,
  `cpu_cores` int NOT NULL,
  `ram_gb` int NOT NULL,
  `gpu` varchar(100) DEFAULT 'NONE',
  `vram_gb` int NOT NULL DEFAULT 0,
  `current_load` int NOT NULL DEFAULT 0,
  `max_concurrent_tasks` int NOT NULL DEFAULT 1,
  `status` enum('ONLINE','BUSY','OFFLINE') NOT NULL DEFAULT 'ONLINE',
  `registered_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `last_heartbeat` timestamp NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_workers_status` (`status`),
  KEY `idx_workers_last_heartbeat` (`last_heartbeat`),
  CONSTRAINT `chk_workers_port` CHECK (`port` BETWEEN 1 AND 65535),
  CONSTRAINT `chk_workers_cpu_cores` CHECK (`cpu_cores` > 0),
  CONSTRAINT `chk_workers_ram_gb` CHECK (`ram_gb` > 0),
  CONSTRAINT `chk_workers_vram_gb` CHECK (`vram_gb` >= 0),
  CONSTRAINT `chk_workers_current_load` CHECK (`current_load` >= 0),
  CONSTRAINT `chk_workers_max_concurrent_tasks` CHECK (`max_concurrent_tasks` > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `worker_supported_models` (
  `worker_id` varchar(36) NOT NULL,
  `model_name` varchar(100) NOT NULL,
  PRIMARY KEY (`worker_id`, `model_name`),
  CONSTRAINT `fk_worker_supported_models_worker`
    FOREIGN KEY (`worker_id`) REFERENCES `workers` (`id`)
    ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tasks` (
  `id` varchar(36) NOT NULL,
  `conversation_id` varchar(36) DEFAULT NULL,
  `prompt` text NOT NULL,
  `task_type` varchar(50) NOT NULL,
  `requested_model` varchar(100) DEFAULT NULL,
  `preferred_node_id` varchar(36) DEFAULT NULL,
  `conversation_mode` enum('NEW_CHAT','SAME_CHAT') NOT NULL DEFAULT 'NEW_CHAT',
  `assigned_worker_id` varchar(36) DEFAULT NULL,
  `status` enum('QUEUED','ASSIGNED','RUNNING','COMPLETED','FAILED','CANCELLED') NOT NULL DEFAULT 'QUEUED',
  `result` longtext,
  `error_message` longtext,
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `started_at` timestamp NULL DEFAULT NULL,
  `completed_at` timestamp NULL DEFAULT NULL,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_tasks_status_created_at` (`status`, `created_at`),
  KEY `idx_tasks_conversation_id` (`conversation_id`),
  KEY `idx_tasks_preferred_node_id` (`preferred_node_id`),
  KEY `idx_tasks_assigned_worker_id` (`assigned_worker_id`),
  CONSTRAINT `fk_tasks_conversation`
    FOREIGN KEY (`conversation_id`) REFERENCES `conversations` (`id`)
    ON DELETE SET NULL,
  CONSTRAINT `fk_tasks_assigned_worker`
    FOREIGN KEY (`assigned_worker_id`) REFERENCES `workers` (`id`)
    ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `worker_execution_history` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `task_id` varchar(36) DEFAULT NULL,
  `worker_id` varchar(36) DEFAULT NULL,
  `status` enum('COMPLETED','FAILED') NOT NULL,
  `started_at` timestamp NOT NULL,
  `completed_at` timestamp NULL DEFAULT NULL,
  `duration_ms` int DEFAULT NULL,
  `result_preview` varchar(500) DEFAULT NULL,
  `error_message` text,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_worker_execution_history_task_id` (`task_id`),
  KEY `idx_worker_execution_history_worker_id` (`worker_id`),
  CONSTRAINT `fk_worker_execution_history_task`
    FOREIGN KEY (`task_id`) REFERENCES `tasks` (`id`)
    ON DELETE SET NULL,
  CONSTRAINT `fk_worker_execution_history_worker`
    FOREIGN KEY (`worker_id`) REFERENCES `workers` (`id`)
    ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

LOCK TABLES `app_users` WRITE;
/*!40000 ALTER TABLE `app_users` DISABLE KEYS */;
INSERT INTO `app_users` (`username`, `password_hash`, `role`)
VALUES ('admin', UNHEX(SHA2('DevForgeAI@2026', 256)), 'ADMIN');
/*!40000 ALTER TABLE `app_users` ENABLE KEYS */;
UNLOCK TABLES;

/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;
/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;
