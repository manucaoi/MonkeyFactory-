package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backpack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.AppScreen
import com.example.data.ControlMode
import com.example.data.GraphicsQuality
import com.example.data.HatType
import com.example.data.MonkeySkin
import com.example.data.ToolType
import com.example.data.UiState
import com.example.data.UserProfile

@Composable
fun HomeLobbyScreen(viewModel: GameViewModel) {
    val profile = viewModel.currentProfile
    val selectedMode = ControlMode.fromId(profile.controlMode)
    val selectedSkin = MonkeySkin.fromId(profile.equippedSkin)
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        "Gilla Primo",
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        if (viewModel.isOfflineMode) "Modo Local Mobile · ${selectedSkin.label}"
                        else "Olá, ${profile.displayName} · ${selectedSkin.label}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(99.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.MonetizationOn, contentDescription = "Moedas", tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                        Text("${profile.coins}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.secondary)
                    }
                }
            }
        }

        if (statusMessage != null) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.small,
                    onClick = { viewModel.clearMessage() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        statusMessage ?: "",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        item {
            val previewPainter = if (LocalInspectionMode.current) {
                painterResource(R.drawable.img_hero_world_1798491873579)
            } else null

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(MaterialTheme.shapes.large)
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), MaterialTheme.shapes.large)
            ) {
                AsyncImage(
                    model = R.drawable.img_hero_world_1798491873579,
                    contentDescription = "Mundo aberto 3D Gilla Primo",
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, MaterialTheme.colorScheme.background.copy(alpha = 0.9f))
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Floresta Esmeralda · 7 Biomas",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Button(
                        onClick = { viewModel.joinRoomAndPlay() },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("play_now_button")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Jogar Agora (Cross-Play)", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // Seleção de Modo: Dual Hand Joysticks / Convencional / VR OpenXR
        item {
            Text(
                "Modo de Controle",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ControlMode.entries.forEach { mode ->
                    val isSelected = mode == selectedMode
                    val icon = when (mode) {
                        ControlMode.MOBILE_DUAL -> Icons.Default.SportsEsports
                        ControlMode.MOBILE_CONV -> Icons.Default.PhoneAndroid
                        ControlMode.VR_OPENXR -> Icons.Default.ViewInAr
                    }
                    Surface(
                        onClick = { viewModel.selectControlMode(mode) },
                        shape = MaterialTheme.shapes.medium,
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        border = if (isSelected) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("mode_${mode.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                icon,
                                contentDescription = mode.label,
                                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(28.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(mode.label, style = MaterialTheme.typography.titleMedium)
                                Text(mode.subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (isSelected) {
                                Icon(Icons.Default.CheckCircle, contentDescription = "Selecionado", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }

        // Navegação para Salas, Loja, Inventário e Configurações
        item {
            Text("Menu Principal", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    MenuTileCard(
                        icon = Icons.Default.Groups,
                        title = "Salas",
                        subtitle = "VR & Mobile",
                        tag = "nav_rooms",
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.navigateTo(AppScreen.ROOMS) }
                    )
                    MenuTileCard(
                        icon = Icons.Default.ShoppingBag,
                        title = "Loja & Skins",
                        subtitle = "4 modelos 3D",
                        tag = "nav_shop",
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.navigateTo(AppScreen.SHOP) }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    MenuTileCard(
                        icon = Icons.Default.Backpack,
                        title = "Inventário",
                        subtitle = "Equipar itens",
                        tag = "nav_inventory",
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.navigateTo(AppScreen.INVENTORY) }
                    )
                    MenuTileCard(
                        icon = Icons.Default.Settings,
                        title = "Configurações",
                        subtitle = "Gráficos & Sticks",
                        tag = "nav_settings",
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.navigateTo(AppScreen.SETTINGS) }
                    )
                }
            }
        }
    }
}

@Composable
private fun MenuTileCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = modifier.testTag(tag)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = title, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(28.dp))
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SubScreenTopBar(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("subscreen_back")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
        }
        Text(title, style = MaterialTheme.typography.headlineMedium)
    }
}

@Composable
fun RoomsScreen(viewModel: GameViewModel) {
    BackHandler { viewModel.navigateTo(AppScreen.HOME) }

    val roomsState by viewModel.publicRoomsState.collectAsStateWithLifecycle()
    val serverUrl by viewModel.nodeServerUrl.collectAsStateWithLifecycle()
    var roomName by remember { mutableStateOf("") }
    var roomCode by remember { mutableStateOf("SELVA-01") }
    var isPrivate by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { SubScreenTopBar("Salas Cross-Play") { viewModel.navigateTo(AppScreen.HOME) } }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Criar ou Entrar por Código", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = roomName,
                        onValueChange = { roomName = it },
                        label = { Text("Nome da sala") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = roomCode,
                        onValueChange = { roomCode = it.uppercase() },
                        label = { Text("Código (ex: FLORESTA-01)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = serverUrl,
                        onValueChange = { viewModel.updateNodeServerUrl(it) },
                        label = { Text("Servidor Node.js (ws://host:8080/ws)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Sala Privada", style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = isPrivate, onCheckedChange = { isPrivate = it })
                    }
                    Button(
                        onClick = { viewModel.joinRoomAndPlay(roomName.ifBlank { "Sala $roomCode" }, roomCode, isPrivate) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("create_join_room_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Entrar na Sala")
                    }
                }
            }
        }

        item { Text("Salas Públicas Ativas", style = MaterialTheme.typography.titleLarge) }

        when (val st = roomsState) {
            is UiState.Loading -> item {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            is UiState.Error -> item {
                Text(st.message, color = MaterialTheme.colorScheme.error)
            }
            is UiState.Success -> {
                if (st.data.isEmpty()) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                            Text(
                                "Nenhuma sala pública encontrada ainda. Crie a primeira acima!",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                } else {
                    items(st.data) { room ->
                        Card(
                            onClick = { viewModel.joinRoomAndPlay(room.name, room.code, false) },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(room.name, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Código: ${room.code} · VR: ${room.vrCount} · Mobile: ${room.mobileCount}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text("ENTRAR", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ShopScreen(viewModel: GameViewModel) {
    BackHandler { viewModel.navigateTo(AppScreen.HOME) }
    val profile = viewModel.currentProfile

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SubScreenTopBar("Loja & Skins") { viewModel.navigateTo(AppScreen.HOME) }
                Text("${profile.coins} moedas", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.secondary)
            }
        }

        item { Text("Skins 3D Completas", style = MaterialTheme.typography.titleLarge) }
        items(MonkeySkin.entries) { skin ->
            val owned = profile.ownedSkins.contains(skin.id)
            val equipped = profile.equippedSkin == skin.id
            val swatch = Color(skin.baseColor[0], skin.baseColor[1], skin.baseColor[2])
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(swatch)
                            .border(2.dp, Color(skin.accentColor[0], skin.accentColor[1], skin.accentColor[2]), CircleShape)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(skin.label, style = MaterialTheme.typography.titleMedium)
                        Text(skin.materialLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                        Text(skin.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Button(
                        onClick = { viewModel.buyOrEquipSkin(skin) },
                        enabled = !equipped,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text(
                            when {
                                equipped -> "Em uso"
                                owned -> "Equipar"
                                else -> "${skin.price}"
                            }
                        )
                    }
                }
            }
        }

        item { Text("Ferramentas de Sobrevivência", style = MaterialTheme.typography.titleLarge) }
        items(ToolType.entries.filter { it != ToolType.NONE }) { tool ->
            val owned = profile.ownedTools.contains(tool.id)
            val equipped = profile.equippedTool == tool.id
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tool.label, style = MaterialTheme.typography.titleMedium)
                        Text(tool.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Button(
                        onClick = { viewModel.buyOrEquipTool(tool) },
                        enabled = !equipped,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text(when { equipped -> "Em uso"; owned -> "Equipar"; else -> "${tool.price}" })
                    }
                }
            }
        }

        item { Text("Chapéus & Acessórios", style = MaterialTheme.typography.titleLarge) }
        items(HatType.entries.filter { it != HatType.NONE }) { hat ->
            val owned = profile.ownedHats.contains(hat.id)
            val equipped = profile.equippedHat == hat.id
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                        Box(
                            Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(hat.color[0], hat.color[1], hat.color[2]))
                        )
                        Text(hat.label, style = MaterialTheme.typography.titleMedium)
                    }
                    Button(
                        onClick = { viewModel.buyOrEquipHat(hat) },
                        enabled = !equipped,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text(when { equipped -> "Em uso"; owned -> "Equipar"; else -> "${hat.price}" })
                    }
                }
            }
        }
    }
}

@Composable
fun InventoryScreen(viewModel: GameViewModel) {
    BackHandler { viewModel.navigateTo(AppScreen.HOME) }
    val profile = viewModel.currentProfile

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { SubScreenTopBar("Inventário") { viewModel.navigateTo(AppScreen.HOME) } }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Estatísticas de Sobrevivência", style = MaterialTheme.typography.titleMedium)
                    Text("Moedas: ${profile.coins}", color = MaterialTheme.colorScheme.secondary)
                    Text("Paredes construídas: ${profile.wallsBuiltTotal}")
                    Text("Monstros atordoados: ${profile.monstersStunnedTotal}")
                }
            }
        }
        item { Text("Suas Skins (${profile.ownedSkins.size})", style = MaterialTheme.typography.titleLarge) }
        items(MonkeySkin.entries.filter { profile.ownedSkins.contains(it.id) }) { skin ->
            val eq = profile.equippedSkin == skin.id
            Card(
                onClick = { viewModel.buyOrEquipSkin(skin) },
                colors = CardDefaults.cardColors(
                    containerColor = if (eq) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${skin.label} (${skin.materialLabel})", fontWeight = FontWeight.SemiBold)
                    if (eq) Text("Equipada", color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        item { Text("Suas Ferramentas (${profile.ownedTools.size})", style = MaterialTheme.typography.titleLarge) }
        items(ToolType.entries.filter { profile.ownedTools.contains(it.id) }) { tool ->
            val eq = profile.equippedTool == tool.id
            Card(
                onClick = { viewModel.buyOrEquipTool(tool) },
                colors = CardDefaults.cardColors(
                    containerColor = if (eq) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(tool.label, fontWeight = FontWeight.SemiBold)
                    if (eq) Text("Equipada", color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(viewModel: GameViewModel) {
    BackHandler { viewModel.navigateTo(AppScreen.HOME) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) {
        try {
            CredentialManager.create(context)
        } catch (_: Exception) {
            null
        }
    }
    val profile = viewModel.currentProfile

    var scale by remember(profile.joystickScale) { mutableDoubleStateOf(profile.joystickScale) }
    var sens by remember(profile.joystickSensitivity) { mutableDoubleStateOf(profile.joystickSensitivity) }
    var reach by remember(profile.joystickReach) { mutableDoubleStateOf(profile.joystickReach) }
    val currentQuality = GraphicsQuality.fromId(profile.graphicsQuality)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { SubScreenTopBar("Configurações") { viewModel.navigateTo(AppScreen.HOME) } }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Qualidade Gráfica & LOD", style = MaterialTheme.typography.titleMedium)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GraphicsQuality.entries.forEach { q ->
                            val active = q == currentQuality
                            Surface(
                                onClick = { viewModel.setGraphicsQuality(q) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        q.label,
                                        color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Ajustes dos Dual Hand Joysticks", style = MaterialTheme.typography.titleMedium)

                    Text("Tamanho: ${"%.2f".format(scale)}x", style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = scale.toFloat(),
                        onValueChange = { scale = it.toDouble() },
                        valueRange = 0.65f..1.5f
                    )

                    Text("Sensibilidade da câmera: ${"%.2f".format(sens)}x", style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = sens.toFloat(),
                        onValueChange = { sens = it.toDouble() },
                        valueRange = 0.5f..2.4f
                    )

                    Text("Alcance das mãos: ${"%.2f".format(reach)}x", style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = reach.toFloat(),
                        onValueChange = { reach = it.toDouble() },
                        valueRange = 0.65f..1.4f
                    )

                    Button(
                        onClick = { viewModel.updateJoystickTuning(scale, sens, reach) },
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text("Salvar Ajustes")
                    }
                }
            }
        }

        if (!viewModel.isOfflineMode) {
            item {
                OutlinedButton(
                    onClick = {
                        viewModel.leaveRoom()
                        signOutUser(credentialManager, scope)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("sign_out_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Sair da Conta Google")
                }
            }
        }
    }
}
