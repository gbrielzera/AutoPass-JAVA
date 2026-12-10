package com.autopass.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Stable, machine-readable error codes exposed to API clients.
 */
public enum ErrorCode {
    VALIDATION_ERROR(HttpStatus.BAD_REQUEST, "Dados da requisição inválidos."),
    MALFORMED_REQUEST(HttpStatus.BAD_REQUEST, "Corpo da requisição inválido."),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "Autenticação necessária."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "Acesso negado."),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Email ou senha inválidos."),
    ACCOUNT_DISABLED(HttpStatus.FORBIDDEN, "Conta desativada."),
    EMAIL_ALREADY_EXISTS(HttpStatus.CONFLICT, "Email já cadastrado."),
    CPF_ALREADY_EXISTS(HttpStatus.CONFLICT, "CPF já cadastrado."),
    PLATE_ALREADY_EXISTS(HttpStatus.CONFLICT, "Placa já cadastrada."),
    TAG_ALREADY_EXISTS(HttpStatus.CONFLICT, "Código de tag já cadastrado."),
    VEHICLE_INACTIVE(HttpStatus.CONFLICT, "Veículo inativo."),
    VEHICLE_ALREADY_HAS_TAG(HttpStatus.CONFLICT, "O veículo já possui uma tag ativa ou bloqueada."),
    INVALID_CLIENT(HttpStatus.UNAUTHORIZED, "Credenciais de cliente inválidas."),
    UNSUPPORTED_GRANT_TYPE(HttpStatus.BAD_REQUEST, "grant_type não suportado: use client_credentials."),
    PARTNER_INACTIVE(HttpStatus.FORBIDDEN, "Parceiro inativo."),
    DOCUMENT_ALREADY_EXISTS(HttpStatus.CONFLICT, "Documento já cadastrado."),
    IDEMPOTENCY_KEY_REUSED(HttpStatus.UNPROCESSABLE_ENTITY,
            "A chave de idempotência já foi usada com um conteúdo diferente."),
    DUPLICATE_REFERENCE(HttpStatus.CONFLICT, "Esta referência já foi cobrada e aprovada."),
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "Recurso não encontrado."),
    CONFLICT(HttpStatus.CONFLICT, "Conflito com o estado atual do recurso."),
    INVALID_AMOUNT(HttpStatus.BAD_REQUEST, "Valor inválido: deve ser positivo e ter no máximo 2 casas decimais."),
    WALLET_BLOCKED(HttpStatus.UNPROCESSABLE_ENTITY, "Carteira bloqueada."),
    INSUFFICIENT_BALANCE(HttpStatus.UNPROCESSABLE_ENTITY, "Saldo insuficiente para realizar a operação."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Erro interno inesperado.");

    private final HttpStatus status;
    private final String defaultMessage;

    ErrorCode(HttpStatus status, String defaultMessage) {
        this.status = status;
        this.defaultMessage = defaultMessage;
    }

    public HttpStatus status() {
        return status;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
