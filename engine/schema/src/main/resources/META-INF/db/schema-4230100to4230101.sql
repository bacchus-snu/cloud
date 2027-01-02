-- Licensed to the Apache Software Foundation (ASF) under one
-- or more contributor license agreements.  See the NOTICE file
-- distributed with this work for additional information
-- regarding copyright ownership.  The ASF licenses this file
-- to you under the Apache License, Version 2.0 (the
-- "License"); you may not use this file except in compliance
-- with the License.  You may obtain a copy of the License at
--
--   http://www.apache.org/licenses/LICENSE-2.0
--
-- Unless required by applicable law or agreed to in writing,
-- software distributed under the License is distributed on an
-- "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
-- KIND, either express or implied.  See the License for the
-- specific language governing permissions and limitations
-- under the License.

--;
-- Schema upgrade from 4.23.0.100 to 4.23.0.101
--;

-- Changes of resource limit requests, each with the request before and after it; those of an Ask are filled when it is decided or withdrawn
CREATE TABLE IF NOT EXISTS `cloud`.`resource_limit_request_change` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `uuid` varchar(40) NOT NULL,
  `request_id` bigint unsigned NOT NULL COMMENT 'request the change is of',
  `seq` bigint unsigned NOT NULL COMMENT 'number of the event of the request that made the change, from 1 for each request',
  `kind` varchar(16) NOT NULL COMMENT 'Ask, Direct, Approve, Reject, Revoke, GiveBack, Cancel, Expire or Remove',
  `state` varchar(16) NOT NULL COMMENT 'Pending, Approved, Rejected or Cancelled for an Ask; Approved for a Direct; Recorded for the other kinds',
  `actor_id` bigint unsigned COMMENT 'user who made the change; null for the system',
  `asked_cpu` bigint unsigned COMMENT 'asked vCPUs of Instances without a GPU',
  `asked_memory_mib` bigint unsigned COMMENT 'asked memory of Instances without a GPU, in MiB',
  `asked_storage_gib` bigint unsigned COMMENT 'asked storage of volumes and snapshots together, in GiB',
  `asked_gpus` text COMMENT 'asked GPUs, a JSON object from GPU type tag to count',
  `asked_expiry` datetime COMMENT 'asked end of the grant; null for none',
  `reason` varchar(1024) COMMENT 'why the account asks',
  `decider_id` bigint unsigned COMMENT 'user who decided the Ask',
  `decided_at` datetime COMMENT 'when the Ask was decided',
  `ended_seq` bigint unsigned NULL COMMENT 'number of the event of the request that decided or withdrew the Ask',
  `comment` varchar(1024) COMMENT 'comment of the decision on an Ask; for the other kinds the comment or reason given',
  `before_state` varchar(16) COMMENT 'state of the request before the change',
  `before_cpu` bigint unsigned COMMENT 'requested vCPUs of Instances without a GPU before the change',
  `before_memory_mib` bigint unsigned COMMENT 'requested memory of Instances without a GPU before the change, in MiB',
  `before_storage_gib` bigint unsigned COMMENT 'requested storage of volumes and snapshots together before the change, in GiB',
  `before_gpus` text COMMENT 'requested GPUs before the change, a JSON object from GPU type tag to count',
  `before_reason` varchar(1024) COMMENT 'reason of the request before the change',
  `before_requested_expiry` datetime COMMENT 'requested end of the grant before the change; null for none',
  `before_approved_cpu` bigint unsigned COMMENT 'granted vCPUs of Instances without a GPU before the change',
  `before_approved_memory_mib` bigint unsigned COMMENT 'granted memory of Instances without a GPU before the change, in MiB',
  `before_approved_storage_gib` bigint unsigned COMMENT 'granted storage of volumes and snapshots together before the change, in GiB',
  `before_approved_gpus` text COMMENT 'granted GPUs before the change, a JSON object from GPU type tag to count',
  `before_approved_expiry` datetime COMMENT 'end of the grant before the change; null for none',
  `before_approver_id` bigint unsigned COMMENT 'user who had decided the request last before the change',
  `before_decided_at` datetime COMMENT 'when the request had been decided last before the change',
  `before_comment` varchar(1024) COMMENT 'comment of the last decision before the change',
  `after_state` varchar(16) COMMENT 'state of the request after the change',
  `after_approved_cpu` bigint unsigned COMMENT 'granted vCPUs of Instances without a GPU after the change',
  `after_approved_memory_mib` bigint unsigned COMMENT 'granted memory of Instances without a GPU after the change, in MiB',
  `after_approved_storage_gib` bigint unsigned COMMENT 'granted storage of volumes and snapshots together after the change, in GiB',
  `after_approved_gpus` text COMMENT 'granted GPUs after the change, a JSON object from GPU type tag to count',
  `after_approved_expiry` datetime COMMENT 'end of the grant after the change; null for none',
  `created` datetime NOT NULL COMMENT 'date the change was made or asked for',
  `removed` datetime COMMENT 'date the change was removed',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_resource_limit_request_change__uuid` (`uuid`),
  UNIQUE KEY `uk_resource_limit_request_change__request_id__seq` (`request_id`, `seq`),
  INDEX `i_resource_limit_request_change__kind__state` (`kind`, `state`),
  CONSTRAINT `fk_resource_limit_request_change__request_id` FOREIGN KEY (`request_id`) REFERENCES `resource_limit_request`(`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_resource_limit_request_change__actor_id` FOREIGN KEY (`actor_id`) REFERENCES `user`(`id`) ON DELETE SET NULL,
  CONSTRAINT `fk_resource_limit_request_change__decider_id` FOREIGN KEY (`decider_id`) REFERENCES `user`(`id`) ON DELETE SET NULL,
  CONSTRAINT `fk_resource_limit_request_change__before_approver_id` FOREIGN KEY (`before_approver_id`) REFERENCES `user`(`id`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
