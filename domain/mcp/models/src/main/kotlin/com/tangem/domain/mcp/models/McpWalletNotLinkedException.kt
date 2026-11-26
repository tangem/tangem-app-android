package com.tangem.domain.mcp.models

/** The backend refused an agent approval because the wallet is not linked to this device. */
class McpWalletNotLinkedException : IllegalStateException("The wallet is not linked to this device")