package com.example.project_nfc_kotlin

import android.nfc.cardemulation.HostApduService
import android.nfc.tech.MifareClassic
import android.os.Bundle
import android.util.Log

class MyHostApduService : HostApduService() {

    companion object {
        private const val TAG = "HCE_MIFARE_SIM"

        // Respostas padrão do protocolo APDU
        val SW_OK = hexToBytes("9000") // Sucesso
        val SW_AUTH_FAILED = hexToBytes("6300") // Falha na autenticação
        val SW_CMD_NOT_ALLOWED = hexToBytes("6986") // Comando não permitido (ex: ler sem autenticar)
        val SW_WRONG_LENGTH = hexToBytes("6700") // Tamanho do comando incorreto
        val SW_UNKNOWN_CMD = hexToBytes("6D00") // Comando desconhecido

        // Comandos MIFARE encapsulados em APDU que o leitor vai enviar
        private const val CMD_SELECT_AID = "00A40400"
        private const val CMD_AUTH = "FF860000"
        private const val CMD_READ_BINARY = "FFB000"
    }

    // Variável para manter o estado: quais setores foram autenticados com sucesso nesta sessão
    private val authenticatedSectors = mutableSetOf<Int>()

    override fun onDeactivated(reason: Int) {
        Log.d(TAG, "Serviço HCE Desativado. Razão: $reason")
        // Limpa a lista de setores autenticados para a próxima sessão
        authenticatedSectors.clear()
    }

    /**
     * Este é o coração da simulação. Ele processa cada comando (APDU)
     * enviado pelo leitor NFC.
     */
    override fun processCommandApdu(commandApdu: ByteArray?, extras: Bundle?): ByteArray {
        if (commandApdu == null) {
            return SW_CMD_NOT_ALLOWED
        }

        val commandHex = commandApdu.toHexString()
        Log.d(TAG, ">>> Comando APDU Recebido: $commandHex")

        // Roteamento do comando: para qual função ele deve ir?
        return when {
            // 1. Comando de Seleção de Aplicação (geralmente o primeiro)
            commandHex.startsWith(CMD_SELECT_AID, ignoreCase = true) -> {
                authenticatedSectors.clear() // Reseta o estado
                Log.d(TAG, "<<< Aplicação selecionada. Respondendo OK.")
                SW_OK
            }

            // 2. Comando de Autenticação
            commandHex.startsWith(CMD_AUTH, ignoreCase = true) -> {
                handleAuthentication(commandApdu)
            }

            // 3. Comando de Leitura de Bloco
            commandHex.startsWith(CMD_READ_BINARY, ignoreCase = true) -> {
                handleReadBlock(commandApdu)
            }

            // Comando desconhecido
            else -> {
                Log.w(TAG, "<<< Comando desconhecido. Respondendo com erro.")
                SW_UNKNOWN_CMD
            }
        }
    }

    /**
     * Lida com o comando de autenticação.
     */
    private fun handleAuthentication(command: ByteArray): ByteArray {
        if (command.size < 12) return SW_WRONG_LENGTH

        val blockNumber = command[8].toInt() and 0xFF
        val keyUsed = command.copyOfRange(10, 16) // A chave que o leitor enviou
        val sector = blockNumber / 4

        // ▼▼▼ LÓGICA DINÂMICA USANDO O MAPA COMPARTILHADO ▼▼▼
        val keyMap = SharedNfcData.keyMapToEmit
        var isAuthenticated = false

        if (keyMap != null) {
            // Temos um mapa de chaves vindo da tag real
            val correctKeysForSector = keyMap[sector]
            if (correctKeysForSector != null) {
                val correctKeyA = correctKeysForSector.first
                val correctKeyB = correctKeysForSector.second
                if (correctKeyA.contentEquals(keyUsed) || correctKeyB.contentEquals(keyUsed)) {
                    isAuthenticated = true
                }
            } else {
                // O setor não estava no mapa, usamos o fallback
                if (MifareClassic.KEY_DEFAULT.contentEquals(keyUsed)) {
                    isAuthenticated = true
                }
            }
        } else {
            // Nenhum mapa de chaves foi carregado, usa apenas o fallback padrão
            Log.w(TAG, "Nenhum mapa de chaves carregado, usando apenas a chave padrão.")
            if (MifareClassic.KEY_DEFAULT.contentEquals(keyUsed)) {
                isAuthenticated = true
            }
        }

        // Responde com base no sucesso ou falha
        if (isAuthenticated) {
            authenticatedSectors.add(sector)
            Log.d(TAG, "<<< Autenticação SUCESSO para o setor $sector.")
            return SW_OK
        } else {
            Log.w(TAG, "<<< Autenticação FALHOU para o setor $sector com a chave ${keyUsed.toHexString()}.")
            return SW_AUTH_FAILED
        }
    }

    /**
     * Lida com o comando de leitura de um bloco.
     */
    private fun handleReadBlock(command: ByteArray): ByteArray {
        // Comando: FF B0 00 [bloco] 10
        val blockNumber = command[3].toInt() and 0xFF
        val sector = blockNumber / 4

        // VERIFICA SE O SETOR FOI AUTENTICADO ANTES
        if (!authenticatedSectors.contains(sector)) {
            Log.w(TAG, "<<< Tentativa de leitura do bloco $blockNumber sem autenticação prévia. Acesso negado.")
            return SW_CMD_NOT_ALLOWED
        }

        // Tenta obter os dados do nosso "quadro de avisos"
        val allData = SharedNfcData.dataToEmit

        if (allData == null || allData.isEmpty()) {
            Log.e(TAG, "Nenhum dado para emitir no SharedNfcData!")
            // Retorna um bloco de zeros como fallback se não houver dados
            return ByteArray(16).plus(SW_OK)
        }

        // Calcula a posição do bloco nos dados gerais
        val startByte = blockNumber * 16
        if (startByte >= allData.size) {
            Log.e(TAG, "Tentativa de ler o bloco $blockNumber, que está fora dos limites dos dados disponíveis (${allData.size} bytes).")
            return ByteArray(16).plus(SW_OK) // Retorna um bloco de zeros
        }

        // Extrai os 16 bytes corretos para aquele bloco
        val endByte = minOf(startByte + 16, allData.size)
        val blockData = allData.copyOfRange(startByte, endByte)

        // Preenche com zeros se o bloco for menor que 16 bytes (caso do último bloco)
        val paddedBlockData = if (blockData.size < 16) {
            blockData + ByteArray(16 - blockData.size)
        } else {
            blockData
        }

        Log.d(TAG, "<<< Leitura do bloco $blockNumber autorizada. Enviando dados: ${paddedBlockData.toHexString()}")

        // Retorna os dados do bloco + o status de sucesso "9000"
        return paddedBlockData.plus(SW_OK)
    }
}

// Funções auxiliares (coloque-as fora da classe, no mesmo arquivo)
fun hexToBytes(hex: String): ByteArray {
    check(hex.length % 2 == 0) { "A string hexadecimal deve ter um número par de caracteres" }
    return hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
