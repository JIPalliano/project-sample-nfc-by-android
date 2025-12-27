package com.example.project_nfc_kotlin

import android.content.Intent
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.MifareClassic
import android.nfc.tech.MifareUltralight
import android.nfc.tech.Ndef
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.isEmpty
import androidx.compose.ui.graphics.colorspace.connect
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

object SharedNfcData {
    // Continua guardando os dados brutos para a função handleReadBlock
    var dataToEmit: ByteArray? = null

    // ▼▼▼ NOVO: Guarda as chaves decodificadas para a função handleAuthentication ▼▼▼
    // Estrutura: Setor -> Par(Chave A, Chave B)
    var keyMapToEmit: Map<Int, Pair<ByteArray, ByteArray>>? = null
}

class MainActivity : ComponentActivity(), NfcAdapter.ReaderCallback {

    private val commonKeys = listOf(
        byteArrayOf(0xA0.toByte(), 0xA1.toByte(), 0xA2.toByte(), 0xA3.toByte(), 0xA4.toByte(), 0xA5.toByte()),
        byteArrayOf(0xB0.toByte(), 0xB1.toByte(), 0xB2.toByte(), 0xB3.toByte(), 0xB4.toByte(), 0xB5.toByte()),
        byteArrayOf(0x4D.toByte(), 0x3A.toByte(), 0x99.toByte(), 0xC3.toByte(), 0x51.toByte(), 0xDD.toByte()),
        byteArrayOf(0x1A.toByte(), 0x98.toByte(), 0x2C.toByte(), 0x7E.toByte(), 0x45.toByte(), 0x9A.toByte()),
        byteArrayOf(0xD3.toByte(), 0xF7.toByte(), 0xD3.toByte(), 0xF7.toByte(), 0xD3.toByte(), 0xF7.toByte()),
        byteArrayOf(0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte(), 0xDD.toByte(), 0xEE.toByte(), 0xFF.toByte()),
        byteArrayOf(0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte()),
        byteArrayOf(0xA0.toByte(), 0xB0.toByte(), 0xC0.toByte(), 0xD0.toByte(), 0xE0.toByte(), 0xF0.toByte()),
        byteArrayOf(0xA1.toByte(), 0xB1.toByte(), 0xC1.toByte(), 0xD1.toByte(), 0xE1.toByte(), 0xF1.toByte()),
        byteArrayOf(0x71.toByte(), 0x4C.toByte(), 0x5C.toByte(), 0x88.toByte(), 0x6E.toByte(), 0x97.toByte()),
        byteArrayOf(0x58.toByte(), 0x7E.toByte(), 0xE5.toByte(), 0xF9.toByte(), 0x35.toByte(), 0x0F.toByte()),
        byteArrayOf(0xA0.toByte(), 0x47.toByte(), 0x8C.toByte(), 0xC3.toByte(), 0x90.toByte(), 0x91.toByte()),
        byteArrayOf(0x53.toByte(), 0x3C.toByte(), 0xB6.toByte(), 0xC7.toByte(), 0x23.toByte(), 0xF6.toByte()),
        byteArrayOf(0x8F.toByte(), 0xD0.toByte(), 0xA4.toByte(), 0xF2.toByte(), 0x56.toByte(), 0xE9.toByte()),
        MifareClassic.KEY_DEFAULT
    )
    private var nfcAdapter: NfcAdapter? = null

    // ▼▼▼ FIX: Declare the missing state variables ▼▼▼
    private var isReadingMode by mutableStateOf(true)
    private var nfcContent by mutableStateOf("Aproxime uma tag NFC para ler...")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        nfcAdapter = NfcAdapter.getDefaultAdapter(this)

        if (nfcAdapter == null) {
            setContent {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Este dispositivo não possui NFC.", fontSize = 18.sp)
                }
            }
            return
        }

        setContent {
            // Your existing setContent UI code can go here.
            // For example:
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(64.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(text = if (isReadingMode) "Modo Leitura" else "Modo Emissão", fontSize = 24.sp)
                    Spacer(modifier = Modifier.height(16.dp))
                    // Adicionado um Column com peso e scroll para o conteúdo
                    Column(modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())) {
                        Text(
                            text = nfcContent,
                            fontSize = 16.sp)
                    }
                    Spacer(modifier = Modifier.height(32.dp))
                    Button(onClick = {
                        isReadingMode = !isReadingMode
                        updateNfcMode()
                    }) {
                        Text(if (isReadingMode) "Trocar para Emissão" else "Trocar para Leitura")
                    }
                }
            }
        }
    }

    override fun onTagDiscovered(tag: Tag?) {
        if (tag == null) return

        Log.d("NFC_READER_CALLBACK", "Tag descoberta: ${tag.id.toHexString()}")

        runOnUiThread {
            processTag(tag)
        }
    }

    private fun processTag(tag: Tag) {
        // Primeiro, verifica se é MifareClassic
//        val mifareClassic = MifareClassic.get(tag)
//        if (mifareClassic != null) {
//            nfcContent = "Tag é MifareClassic! Tentando ler..."
//            lifecycleScope.launch {
//                val (data, log) = readMifareClassicTag(mifareClassic)
//                if (data != null) {
//                    SharedNfcData.dataToEmit = data
//                    nfcContent = "Dados MIFARE Classic lidos e prontos para emitir."
//                    // Para depuração, você pode adicionar os dados ao log:
//                     nfcContent += "\n${data.joinToString("") { "%02x".format(it) }}"
//                } else {
//                    nfcContent = log
//                }
//            }
//            return // Sai da função após processar como Classic
//        }

        // Se não for Classic, verifica se é MifareUltralight
        val mifareUltralight = MifareUltralight.get(tag)
        if (mifareUltralight != null) {
            nfcContent = "Tag é MifareUltralight! Tentando ler..."
            lifecycleScope.launch {
                val (data, log) = readMifareUltralightTag(mifareUltralight)
                if (data != null) {
                    SharedNfcData.dataToEmit = data
                    nfcContent = "Dados MIFARE Ultralight lidos e prontos para emitir."
                    // Para depuração:
                     nfcContent += "\n${data.joinToString("") { "%02x".format(it) }}"
                } else {
                    nfcContent = log
                }
            }
            return // Sai da função após processar como Ultralight
        }

        val ndef = Ndef.get(tag)
        if (ndef != null) {
            nfcContent = "Tag NDEF (possível DFE) detectada! Lendo..."
            lifecycleScope.launch {
                val (data, log) = readNdefTag(ndef)
                if (data != null) {
                    // Para NDEF, o "dado a emitir" pode não fazer sentido da mesma forma,
                    // mas podemos armazenar o payload bruto se quisermos.
                    SharedNfcData.dataToEmit = data
                    nfcContent = "URL do DFE lida com sucesso:\n\n$log"
                } else {
                    nfcContent = log
                }
            }
            return // Sai da função após processar como NDEF
        }

        // Se não for nenhuma das tecnologias suportadas, mostra as tecnologias genéricas
        val technologies = tag.techList.joinToString(", ")
        nfcContent = """Tag não suportada detectada com tecnologias: $technologies"""
    }

    // ▼▼▼ ADICIONE ESTA NOVA FUNÇÃO COMPLETA DENTRO DA MainActivity ▼▼▼
    private suspend fun readNdefTag(ndef: Ndef): Pair<ByteArray?, String> = withContext(Dispatchers.IO) {
        val fullLogBuilder = StringBuilder()

        try {
            ndef.connect()
            fullLogBuilder.appendLine("Conexão NDEF estabelecida.")

            val ndefMessage = ndef.ndefMessage
            if (ndefMessage == null) {
                fullLogBuilder.appendLine("A tag está formatada como NDEF, mas não contém nenhuma mensagem.")
                return@withContext Pair(null, fullLogBuilder.toString())
            }

            val records = ndefMessage.records
            if (records.isEmpty()) {
                fullLogBuilder.appendLine("A mensagem NDEF está vazia (não contém registros).")
                return@withContext Pair(null, fullLogBuilder.toString())
            }

            fullLogBuilder.appendLine("Encontrado(s) ${records.size} registro(s) NDEF.")

            // Para um DFE, geralmente estamos interessados no primeiro registro, que deve ser uma URL.
            val firstRecord = records[0]

            // Verifica se o registro é do tipo URI (Tnf = 0x03)
            if (firstRecord.tnf == NdefRecord.TNF_WELL_KNOWN && firstRecord.type.contentEquals(NdefRecord.RTD_URI)) {
                val uri = firstRecord.toUri()
                Log.d("NDEF_READER", "URI lida: $uri")
                // Retorna o payload bruto e a URI como log para exibição
                return@withContext Pair(firstRecord.payload, uri.toString())
            } else {
                // Se não for uma URI, apenas mostramos o tipo do registro
                val recordType = String(firstRecord.type, Charsets.UTF_8)
                fullLogBuilder.appendLine("O primeiro registro não é uma URL (URI). Tipo do registro: $recordType")
                return@withContext Pair(firstRecord.payload, fullLogBuilder.toString())
            }

        } catch (e: Exception) { // Usamos Exception geral para cobrir FormatException também
            val errorMsg = "\nERRO GERAL ao ler a tag NDEF: ${e.message}"
            fullLogBuilder.appendLine(errorMsg)
            Log.e("NDEF_READER", errorMsg, e)
            return@withContext Pair(null, fullLogBuilder.toString())
        } finally {
            try {
                if (ndef.isConnected) {
                    ndef.close()
                }
            } catch (e: IOException) {
                Log.e("NDEF_READER", "Erro ao fechar a conexão NDEF.", e)
            }
        }
    }

    private suspend fun readMifareUltralightTag(ultralight: MifareUltralight): Pair<ByteArray?, String> = withContext(Dispatchers.IO) {
        val fullLogBuilder = StringBuilder()
        val allData = mutableListOf<ByteArray>()

        fullLogBuilder.appendLine("--- Iniciando Leitura da Tag MIFARE Ultralight ---")

        try {
            ultralight.connect()
            fullLogBuilder.appendLine("Conexão estabelecida.")

            // MIFARE Ultralight lê páginas em blocos de 4.
            // Vamos ler as primeiras 16 páginas, que é o tamanho de uma Ultralight padrão.
            // Para tipos EV1 ou C, você pode precisar ler mais.
            val pagesToRead = 16
            for (i in 0 until pagesToRead step 4) {
                try {
                    // readPages retorna 4 páginas (16 bytes) de uma vez
                    val pageData = ultralight.readPages(i)
                    allData.add(pageData)
                    val hexString = pageData.joinToString("") { "%02x".format(it) }
                    fullLogBuilder.appendLine("Páginas ${i} a ${i + 3}: $hexString")
                } catch (e: IOException) {
                    val errorMsg = "Erro ao ler páginas a partir de $i: ${e.message}"
                    fullLogBuilder.appendLine(errorMsg)
                    Log.e("MIFARE_ULTRALIGHT", errorMsg, e)
                    // Em Ultralight, um erro geralmente significa que não há mais páginas, então podemos parar.
                    break
                }
            }

        } catch (e: IOException) {
            val errorMsg = "\nERRO GERAL: ${e.message}. A tag pode ter sido removida."
            fullLogBuilder.appendLine(errorMsg)
            Log.e("MIFARE_ULTRALIGHT", errorMsg, e)
        } finally {
            try {
                if (ultralight.isConnected) {
                    ultralight.close()
                }
            } catch (e: IOException) {
                Log.e("MIFARE_ULTRALIGHT", "Erro ao fechar a conexão.", e)
            }
        }

        // Junta todos os dados lidos
        val combinedData = if (allData.isNotEmpty()) {
            val totalSize = allData.sumOf { it.size }
            val result = ByteArray(totalSize)
            var currentPosition = 0
            for (block in allData) {
                System.arraycopy(block, 0, result, currentPosition, block.size)
                currentPosition += block.size
            }
            result
        } else {
            null
        }

        return@withContext Pair(combinedData, fullLogBuilder.toString())
    }

    private fun updateNfcMode() {
        if (isReadingMode) {
            Log.d("NFC_MODE", "Entrando no Modo Leitura (usando ReaderMode)")
            nfcAdapter?.enableReaderMode(
                this,
                this,
                NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK,
                null
            )
        } else {
            Log.d("NFC_MODE", "Entrando no Modo Emissão")
            nfcAdapter?.disableReaderMode(this)
        }
    }

    override fun onResume() {
        super.onResume()
        updateNfcMode()
    }

    override fun onPause() {
        super.onPause()
        nfcAdapter?.disableReaderMode(this)
        Log.d("NFC_MODE", "ReaderMode desabilitado em onPause.")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        Log.d("NFC_INTENT", "onNewIntent chamado com a ação: ${intent.action}")
        if (NfcAdapter.ACTION_TECH_DISCOVERED == intent.action ||
            NfcAdapter.ACTION_NDEF_DISCOVERED == intent.action ||
            NfcAdapter.ACTION_TAG_DISCOVERED == intent.action) {
            val tag: Tag? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(NfcAdapter.EXTRA_TAG, Tag::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)
            }
            tag?.let { processTag(it) }
        }
    }

    // ▼▼▼ ADICIONE ESTA FUNÇÃO AUXILIAR ▼▼▼
    private fun tryAuthenticate(mifare: MifareClassic, sectorIndex: Int): Boolean {
        for (key in commonKeys) {
            try {
                if (mifare.authenticateSectorWithKeyA(sectorIndex, key)) {
                    Log.d("MIFARE_AUTH", "Setor $sectorIndex autenticado com KeyA: ${key.toHexString()}")
                    return true
                } else if (mifare.authenticateSectorWithKeyB(sectorIndex, key)) {
                    Log.d("MIFARE_AUTH", "Setor $sectorIndex autenticado com KeyB: ${key.toHexString()}")
                    return true
                }
            } catch (e: IOException) {
                // Ignora erros de autenticação (transceive failed) e continua para a próxima chave
                Log.w("MIFARE_AUTH", "Falha ao tentar a chave ${key.toHexString()} no setor $sectorIndex")
            }
        }
        return false // Nenhuma das chaves funcionou
    }

    /**
     * Decodifica os trailers (últimos blocos de cada setor) em uma lista de blocos MIFARE Classic.
     *
     * @param allDataBlocks Lista mutável contendo todos os blocos lidos (como ByteArray)
     */
    fun decodeMifareTrailers(allDataBlocks: MutableList<ByteArray>) {
        for ((index, blockData) in allDataBlocks.withIndex()) {
            // Um trailer sempre tem 16 bytes
            if (blockData.size != 16) continue

            // Extrai as partes
            val keyA = blockData.copyOfRange(0, 6)
            val accessBits = blockData.copyOfRange(6, 10)
            val keyB = blockData.copyOfRange(10, 16)

            // Monta o texto decodificado
            val info = buildString {
                appendLine("---- Trailer do bloco $index ----")
                appendLine("Key A: ${keyA.joinToString(" ") { "%02X".format(it) }}")
                appendLine("Access Bits: ${accessBits.joinToString(" ") { "%02X".format(it) }}")
                appendLine("Key B: ${keyB.joinToString(" ") { "%02X".format(it) }}")
            }

            Log.d("MIFARE_TRAILER", info)
        }
    }

    private fun decodeAndStoreKeys(rawData: ByteArray, sectorCount: Int) {
        val decodedKeyMap = mutableMapOf<Int, Pair<ByteArray, ByteArray>>()
        val blocksPerSector =4 // Para MIFARE Classic 1K

        for (sector in 0 until sectorCount) {
            val trailerBlockIndex = (sector * blocksPerSector) + (blocksPerSector - 1)
            val trailerStartByte = trailerBlockIndex * 16

            // Garante que o trailer está dentro dos dados lidos
            if ((trailerStartByte + 16) <= rawData.size) {
                val trailerData = rawData.copyOfRange(trailerStartByte, trailerStartByte + 16)
                val keyA = trailerData.copyOfRange(0, 6)
                val keyB = trailerData.copyOfRange(10, 16)

                decodedKeyMap[sector] = Pair(keyA, keyB)
                Log.d("KEY_DECODER", "Setor $sector: KeyA=${keyA.toHexString()}, KeyB=${keyB.toHexString()}")
            } else {
                Log.w("KEY_DECODER", "Não foi possível encontrar o trailer do setor $sector nos dados lidos.")
            }
        }
        SharedNfcData.keyMapToEmit = decodedKeyMap
    }


    // Make sure this function exists in your class
    // Substitua sua função readMifareClassicTag por esta versão completa e corrigida
    private suspend fun readMifareClassicTag(mifare: MifareClassic): Pair<ByteArray?, String> = withContext(Dispatchers.IO) {
        val fullLogBuilder = StringBuilder()
        val allDataBlocks = mutableListOf<ByteArray>()

        fullLogBuilder.appendLine("--- Iniciando Dump Completo da Tag MIFARE Classic ---")

        try {
            // 1. Conectar à tag
            mifare.connect()
            fullLogBuilder.appendLine("Conexão estabelecida.")
            Log.d("MIFARE_DUMP", "Conexão estabelecida.")

            // 2. Loop por todos os setores da tag
            for (sectorIndex in 0 until mifare.sectorCount) {
                fullLogBuilder.appendLine("\n--- Setor $sectorIndex ---")
                Log.d("MIFARE_DUMP", "Lendo Setor $sectorIndex")

                // 3. Tentar autenticar o setor com as chaves padrão
                val isAuthenticated = tryAuthenticate(mifare, sectorIndex)


                if (isAuthenticated) {
                    fullLogBuilder.appendLine("Autenticação: SUCESSO")
                    Log.d("MIFARE_DUMP", "Setor $sectorIndex: Autenticação bem-sucedida.")

                    // 4. Loop pelos blocos dentro do setor autenticado
                    val blockCountInSector = mifare.getBlockCountInSector(sectorIndex)
                    val firstBlockOfSector = mifare.sectorToBlock(sectorIndex)

                    for (blockIndexInSector in 0 until blockCountInSector) {
                        // O último bloco do setor é o Trailer, que contém as chaves. Vamos ignorá-lo.
//                        if (blockIndexInSector == blockCountInSector - 1) {
////                            fullLogBuilder.appendLine("Bloco ${firstBlockOfSector + blockIndexInSector}: (Sector Trailer - Ignorado)")
//                            continue
//                        }

                        val blockIndex = firstBlockOfSector + blockIndexInSector
                        try {
                            // 5. Ler o bloco de dados
                            val blockData = mifare.readBlock(blockIndex)
                            allDataBlocks.add(blockData) // Adiciona os dados à lista
                            decodeMifareTrailers(allDataBlocks)

                            val hexString = blockData.joinToString("") { "%02x".format(it) }
                            val blockInfo = "Bloco $blockIndex: $hexString"
//                            fullLogBuilder.appendLine(blockInfo)
                            Log.d("MIFARE_DUMP", blockInfo)

                        } catch (e: IOException) {
                            val errorMsg = "Bloco $blockIndex: Erro de I/O ao ler (${e.message})"
                            fullLogBuilder.appendLine(errorMsg)
                            Log.e("MIFARE_DUMP", errorMsg)
                        }
                    }
                } else {
                    val authFailedMsg = "Autenticação: FALHOU. Chaves podem ser diferentes da padrão."
                    fullLogBuilder.appendLine(authFailedMsg)
                    Log.w("MIFARE_DUMP", "Setor $sectorIndex: $authFailedMsg")
                }
            }

        } catch (e: IOException) {
            val errorMsg = "\nERRO GERAL: ${e.message}. A tag pode ter sido removida."
            fullLogBuilder.appendLine(errorMsg)
            Log.e("MIFARE_DUMP", errorMsg, e)
        } finally {
            // 6. SEMPRE fechar a conexão
            try {
                if (mifare.isConnected) {
                    mifare.close()
                    Log.d("MIFARE_DUMP", "Conexão fechada.")
                }
            } catch (e: IOException) {
                Log.e("MIFARE_DUMP", "Erro ao fechar a conexão.", e)
            }
        }

        // 7. Junta todos os blocos de dados lidos em um único ByteArray
        val combinedData = if (allDataBlocks.isNotEmpty()) {
            // Cria um ByteArray com o tamanho total e copia os dados de cada bloco
            val totalSize = allDataBlocks.sumOf { it.size }
            val result = ByteArray(totalSize)
            var currentPosition = 0
            for (block in allDataBlocks) {
                System.arraycopy(block, 0, result, currentPosition, block.size)
                currentPosition += block.size
            }
            result
        } else {
            null
        }

        // Retorna os dados combinados e o log completo
        // Se a leitura foi bem-sucedida, decodifica as chaves dos trailers
        if (combinedData != null) {
            // ▼▼▼ ADICIONE A CHAMADA AQUI ▼▼▼
            decodeAndStoreKeys(combinedData, mifare.sectorCount)
        }

        // Retorna os dados combinados e o log completo
        return@withContext Pair(combinedData, fullLogBuilder.toString())
    }

    fun ByteArray.toHexString(): String = joinToString("") { "%02x".format(it) }
}
