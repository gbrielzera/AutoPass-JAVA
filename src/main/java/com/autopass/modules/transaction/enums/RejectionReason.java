package com.autopass.modules.transaction.enums;

public enum RejectionReason {
    TAG_NOT_FOUND("Tag não encontrada."),
    TAG_BLOCKED("Tag bloqueada."),
    TAG_INACTIVE("Tag inativa."),
    VEHICLE_INACTIVE("Veículo inativo."),
    OWNER_INACTIVE("Conta do proprietário desativada."),
    WALLET_BLOCKED("Carteira bloqueada."),
    INSUFFICIENT_BALANCE("Saldo insuficiente para realizar a operação.");

    private final String message;

    RejectionReason(String message) {
        this.message = message;
    }

    public String message() {
        return message;
    }
}
