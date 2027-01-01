// Licensed to the Apache Software Foundation (ASF) under one
// or more contributor license agreements.  See the NOTICE file
// distributed with this work for additional information
// regarding copyright ownership.  The ASF licenses this file
// to you under the Apache License, Version 2.0 (the
// "License"); you may not use this file except in compliance
// with the License.  You may obtain a copy of the License at
//
//   http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing,
// software distributed under the License is distributed on an
// "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
// KIND, either express or implied.  See the License for the
// specific language governing permissions and limitations
// under the License.
package com.cloud.vm;

import java.text.Normalizer;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import com.cloud.exception.InvalidParameterValueException;

public interface VmDetailConstants {
    String KEYBOARD = "keyboard";
    String CPU_CORE_PER_SOCKET = "cpu.corespersocket";
    String CPU_THREAD_PER_CORE = "cpu.threadspercore";
    String ROOT_DISK_SIZE = "rootdisksize";
    String BOOT_MODE = "boot.mode";
    String NAME_ON_HYPERVISOR= "nameonhypervisor";

    // VMware specific
    String NIC_ADAPTER = "nicAdapter";
    String ROOT_DISK_CONTROLLER = "rootDiskController";
    String DATA_DISK_CONTROLLER = "dataDiskController";
    String SVGA_VRAM_SIZE = "svga.vramSize";
    String NESTED_VIRTUALIZATION_FLAG = "nestedVirtualizationFlag";
    String RAM_RESERVATION = "ramReservation";

    // XenServer specific (internal)
    String HYPERVISOR_TOOLS_VERSION = "hypervisortoolsversion";
    String PLATFORM = "platform";
    String TIME_OFFSET = "timeoffset";

    // KVM specific (internal)
    String KVM_VNC_PORT = "kvm.vnc.port";
    String KVM_VNC_ADDRESS = "kvm.vnc.address";
    String KVM_VNC_PASSWORD = "kvm.vnc.password";
    String KVM_GUEST_OS_MACHINE_TYPE = "kvm.guest.os.machine.type";

    // KVM specific, custom virtual GPU hardware
    String VIDEO_HARDWARE = "video.hardware";
    String VIDEO_RAM = "video.ram";

    //KVM specific, loop threads for block IO requests
    String IOTHREADS = "iothreads";
    String IO_POLICY = "io.policy";

    // KVM specific, the number of queues for multiqueue NICs
    String NIC_MULTIQUEUE_NUMBER = "nic.multiqueue.number";
    String NIC_PACKED_VIRTQUEUES_ENABLED = "nic.packed.virtqueues.enabled";

    // KVM specific, disk controllers
    String KVM_SKIP_FORCE_DISK_CONTROLLER = "skip.force.disk.controller";

    // Mac OSX guest specific (internal)
    String SMC_PRESENT = "smc.present";
    String FIRMWARE = "firmware";

    // VM deployment with custom compute offering params
    String CPU_NUMBER = "cpuNumber";
    String CPU_SPEED = "cpuSpeed";
    String MEMORY = "memory";
    List<String> SIZE_DETAILS = List.of(CPU_NUMBER, CPU_SPEED, MEMORY);

    Pattern PLAIN_NAME = Pattern.compile("[!-~]([ -~]*[!-~])?");

    /**
     * @return whether the detail name is of visible ASCII characters, with spaces only inside. The database takes such names for the same
     *         one only when they differ in case, as the comparisons here do; others it may take for a name they are not.
     */
    static boolean isPlainName(String name) {
        return name != null && PLAIN_NAME.matcher(name).matches();
    }

    /**
     * @return whether a detail of an Instance may be given the name: a {@link #isPlainName(String) plain} one, and not one of
     *         {@link #SIZE_DETAILS} in another spelling
     */
    static boolean isAllowedName(String name) {
        String sizeDetail = sizeDetail(name);
        return isPlainName(name) && (sizeDetail == null || sizeDetail.equals(name));
    }

    /**
     * Checks the details that a caller gives an Instance, wherever they come in.
     *
     * @param details the details by their names, or null for none
     * @throws InvalidParameterValueException when a name is not an {@link #isAllowedName(String) allowed} one
     */
    static void checkNames(Map<String, ?> details) {
        if (details == null) {
            return;
        }
        for (String name : details.keySet()) {
            if (!isPlainName(name)) {
                throw new InvalidParameterValueException(String.format("The name of the detail [%s] must be of visible ASCII characters, with spaces only inside", name));
            }
            if (!isAllowedName(name)) {
                throw new InvalidParameterValueException(String.format("The detail [%s] is to be named %s", name, sizeDetail(name)));
            }
        }
    }

    /**
     * @return the one of the stored names that the detail name is, regardless of case unless it is there exactly, or the name itself when
     *         none is
     */
    static String storedName(Collection<String> storedNames, String name) {
        return storedNames.contains(name) ? name : storedNames.stream().filter(name::equalsIgnoreCase).findFirst().orElse(name);
    }

    /**
     * The size of an Instance on a custom offering is counted when it starts and again when it stops, so these details change only while it
     * is stopped.
     *
     * @return the detail of {@link #SIZE_DETAILS} that the database takes the name for, which compares names regardless of case, accents and
     *         trailing spaces, or null when it is none of them
     */
    static String sizeDetail(String name) {
        if (name == null) {
            return null;
        }
        String plain = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("[\\p{M}\\p{C}]", "").trim();
        return SIZE_DETAILS.stream().filter(plain::equalsIgnoreCase).findFirst().orElse(null);
    }

    // Misc details for internal usage (not to be set/changed by user or admin)
    String CPU_OVER_COMMIT_RATIO = "cpuOvercommitRatio";
    String MEMORY_OVER_COMMIT_RATIO = "memoryOvercommitRatio";
    String MESSAGE_RESERVED_CAPACITY_FREED_FLAG = "Message.ReservedCapacityFreed.Flag";
    String DEPLOY_VM = "deployvm";
    String SSH_PUBLIC_KEY = "SSH.PublicKey";
    String SSH_KEY_PAIR_NAMES = "SSH.KeyPairNames";
    String PASSWORD = "password";
    String ENCRYPTED_PASSWORD = "Encrypted.Password";

    String CONFIG_DRIVE_LOCATION = "configDriveLocation";
    String LAST_CONFIG_DRIVE_LOCATION = "lastConfigDriveLocation";

    String SKIP_DRS = "skipFromDRS";

    // VM import with nic, disk and custom params for custom compute offering
    String NIC = "nic";
    String NETWORK = "network";
    String IP4_ADDRESS = "ip4Address";
    String IP6_ADDRESS = "ip6Address";
    String DISK = "disk";
    String DISK_OFFERING = "diskOffering";

    String DEPLOY_AS_IS_CONFIGURATION = "configurationId";
    String KEY_PAIR_NAMES = "keypairnames";
    String CKS_CONTROL_NODE_LOGIN_USER = "controlNodeLoginUser";
    String CKS_NODE_TYPE = "node";
    String OFFERING = "offering";
    String TEMPLATE = "template";
    String AFFINITY_GROUP = "affinitygroup";

    // VMware to KVM VM migrations specific
    String VMWARE_TO_KVM_PREFIX = "vmware-to-kvm";
    String VMWARE_VCENTER_HOST = String.format("%s-vcenter", VMWARE_TO_KVM_PREFIX);
    String VMWARE_DATACENTER_NAME = String.format("%s-datacenter", VMWARE_TO_KVM_PREFIX);
    String VMWARE_CLUSTER_NAME = String.format("%s-cluster", VMWARE_TO_KVM_PREFIX);
    String VMWARE_VCENTER_USERNAME = String.format("%s-username", VMWARE_TO_KVM_PREFIX);
    String VMWARE_VCENTER_PASSWORD = String.format("%s-password", VMWARE_TO_KVM_PREFIX);
    String VMWARE_VM_NAME = String.format("%s-vmname", VMWARE_TO_KVM_PREFIX);
    String VMWARE_HOST_NAME = String.format("%s-host", VMWARE_TO_KVM_PREFIX);
    String VMWARE_DISK = String.format("%s-disk", VMWARE_TO_KVM_PREFIX);
    String VMWARE_MAC_ADDRESSES = String.format("%s-mac-addresses", VMWARE_TO_KVM_PREFIX);

    // TPM
    String VIRTUAL_TPM_ENABLED = "virtual.tpm.enabled";
    String VIRTUAL_TPM_MODEL = "virtual.tpm.model";
    String VIRTUAL_TPM_VERSION = "virtual.tpm.version";

    // CPU mode and model, ADMIN only
    String GUEST_CPU_MODE = "guest.cpu.mode";
    String GUEST_CPU_MODEL = "guest.cpu.model";

    // the prefix of the Instance's hostname and SSH name, fixed at its creation; ADMIN only
    String SSH_NAME_PREFIX = "ssh.name.prefix";
    // the hostname that the guest of the Instance takes, fixed at the Instance's creation; ADMIN only
    String GUEST_HOSTNAME = "guest.hostname";
    List<String> NAMING_DETAILS = List.of(SSH_NAME_PREFIX, GUEST_HOSTNAME);

    /**
     * @return whether the detail name is {@link #SSH_NAME_PREFIX} regardless of case, as detail names compare in the database
     */
    static boolean isSshNamePrefix(String name) {
        return SSH_NAME_PREFIX.equalsIgnoreCase(name);
    }

    /**
     * @return the detail of {@link #NAMING_DETAILS} that the detail name is regardless of case, as detail names compare in the database,
     *         or null when it is none of them
     */
    static String namingDetail(String name) {
        return NAMING_DETAILS.stream().filter(detail -> detail.equalsIgnoreCase(name)).findFirst().orElse(null);
    }

    static boolean isNamingDetail(String name) {
        return namingDetail(name) != null;
    }

    // Lease related
    String INSTANCE_LEASE_EXPIRY_DATE = "leaseexpirydate";
    String INSTANCE_LEASE_EXPIRY_ACTION = "leaseexpiryaction";
    String INSTANCE_LEASE_EXECUTION = "leaseactionexecution";
    // the hour of the narrowest expiry warning window already warned for the current lease
    String INSTANCE_LEASE_EXPIRY_WARNING = "leaseexpirywarning";
    // set while a stop and start continue the running session (a forced reboot, an HA restart, the restart of a reinstall)
    String RESTART_IN_PROGRESS = "restartinprogress";
    /**
     * Lifecycle state that only its owning manager writes, one key at a time. A save or removal of an Instance's whole
     * detail set leaves these as they are, so that a copy of the set read earlier can neither drop nor revive them, and
     * no caller sets or removes them as details.
     */
    Set<String> LIFECYCLE_STATE_DETAILS = Set.of(INSTANCE_LEASE_EXPIRY_DATE, INSTANCE_LEASE_EXPIRY_ACTION, INSTANCE_LEASE_EXECUTION,
            INSTANCE_LEASE_EXPIRY_WARNING, RESTART_IN_PROGRESS);

    /**
     * @return whether the detail name is one of {@link #LIFECYCLE_STATE_DETAILS} regardless of case, as detail names compare in the
     *         database
     */
    static boolean isLifecycleState(String name) {
        return name != null && LIFECYCLE_STATE_DETAILS.stream().anyMatch(name::equalsIgnoreCase);
    }

    // External orchestrator related
    String MAC_ADDRESS = "mac_address";
    String EXPUNGE_EXTERNAL_VM = "expunge.external.vm";
    String EXTERNAL_DETAIL_PREFIX = "External:";
    String CLOUDSTACK_VM_DETAILS = "cloudstack.vm.details";
    String CLOUDSTACK_VLAN = "cloudstack.vlan";

    // KVM Checkpoints related
    String ACTIVE_CHECKPOINT_ID = "active.checkpoint.id";
    String ACTIVE_CHECKPOINT_CREATE_TIME = "active.checkpoint.create.time";
    String LAST_CHECKPOINT_ID = "last.checkpoint.id";
    String LAST_CHECKPOINT_CREATE_TIME = "last.checkpoint.create.time";

    // KBOSS specific
    String LINKED_VOLUMES_SECONDARY_STORAGE_UUIDS = "linkedVolumesSecondaryStorageUuids";
    String VALIDATION_COMMAND = "backupValidationCommand";
    String VALIDATION_COMMAND_ARGUMENTS = "backupValidationCommandArguments";
    String VALIDATION_COMMAND_EXPECTED_RESULT = "backupValidationCommandExpectedResult";
    String VALIDATION_COMMAND_TIMEOUT = "backupValidationCommandTimeout";
    String VALIDATION_SCREENSHOT_WAIT = "backupValidationScreenshotWait";
    String VALIDATION_BOOT_TIMEOUT = "backupValidationBootTimeout";
    String LAST_KNOWN_STATE = "last_known_state";
}
