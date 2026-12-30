package com.fixora.agent.client;

import com.fixora.agent.protocol.StartScanCommand;

@FunctionalInterface
public interface AgentCommandHandler {

    void onStartScan(StartScanCommand command);
}
