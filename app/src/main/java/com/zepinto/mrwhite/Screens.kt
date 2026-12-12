package com.zepinto.mrwhite

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

private val CardShape = RoundedCornerShape(30.dp)

/** What the stage transition shows: the game as it was when that screen was last current. */
private data class Shown(val state: UiState, val rules: Boolean)

@Composable
fun MrWhiteApp(vm: GameViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val t = state.lang.strings
    val owner = LocalLifecycleOwner.current
    var confirmLeave by remember { mutableStateOf(false) }
    var showRules by rememberSaveable { mutableStateOf(false) }
    val tilt = rememberTilt()
    val sfx: (Cue, Float) -> Unit = remember(vm) { { cue, rate -> vm.play(cue, rate) } }

    // A face-up card must never stay on screen when the app is left; it counts as seen.
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) vm.onPause()
            if (event == Lifecycle.Event.ON_RESUME) vm.onResume()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    BackHandler(enabled = state.stage != Stage.SETUP) {
        if (state.cardUp) vm.hide() else confirmLeave = true
    }
    // Declared after the leave handler so it wins: Back closes the rules page first.
    BackHandler(enabled = showRules) { showRules = false }

    CompositionLocalProvider(LocalStrings provides t, LocalSfx provides sfx, LocalTilt provides tilt) {
        if (confirmLeave) {
            PartyDialog(
                title = t.leaveTitle,
                text = t.leaveText,
                confirm = t.leave,
                dismiss = t.stay,
                onConfirm = { confirmLeave = false; vm.backToSetup() },
                onDismiss = { confirmLeave = false },
            )
        }
        Box(Modifier.fillMaxSize()) {
            Backdrop(Modifier.matchParentSize())
            // Each screen keeps the state it was last shown with while it animates out, so a screen that is leaving
            // never reads a game that has already moved on.
            AnimatedContent(
                targetState = Shown(state, showRules),
                contentKey = { if (it.rules) "rules" else it.state.stage },
                transitionSpec = {
                    (fadeIn(tween(260, delayMillis = 90)) + scaleIn(tween(340, delayMillis = 90), initialScale = 0.92f)) togetherWith
                        (fadeOut(tween(150)) + scaleOut(tween(220), targetScale = 1.06f))
                },
                label = "stage",
            ) { shown ->
                val s = shown.state
                if (shown.rules) {
                    RulesScreen(onBack = { showRules = false })
                } else when (s.stage) {
                    Stage.SETUP -> SetupScreen(
                        state = s,
                        onAdd = vm::addPlayer,
                        onRemove = vm::removePlayer,
                        onImpostors = vm::adjustImpostors,
                        onLanguage = vm::setLanguage,
                        onStart = vm::startGame,
                        onRules = { showRules = true },
                        onMusic = { vm.setMusic(!s.musicOn) },
                    )
                    Stage.TABLE -> CardScreen(s, onFlip = vm::flip, onHide = vm::hide, onNext = vm::next)
                    Stage.DISCUSSION -> DiscussionScreen(s, onStartVoting = vm::startVoting, onRules = { showRules = true })
                    Stage.VOTE -> VoteScreen(s, onVote = vm::voteOut)
                    Stage.ELIMINATED -> ResultScreen(s, onGuess = vm::guessWord, onContinue = vm::continueAfterElimination)
                    Stage.GAME_OVER -> GameOverScreen(s, onNewRound = vm::newRound, onSetup = vm::backToSetup)
                }
            }
        }
    }
}

private fun roleEmoji(role: Role) = when (role) {
    Role.CIVILIAN -> "🙂"
    Role.UNDERCOVER -> "🕵️"
    Role.MR_WHITE -> "👻"
}

private fun roleColor(role: Role) = when (role) {
    Role.CIVILIAN -> Palette.Mint
    Role.UNDERCOVER -> Palette.Coral
    Role.MR_WHITE -> Palette.Lilac
}

/** A note of a rising scale: the n-th sound of a run is a semitone higher than the one before. */
private fun scaleRate(n: Int) = 0.8f * 2f.pow(min(n, 14) / 12f)

/** A screen title: big, bold, standing on a hard coloured shadow. */
@Composable
private fun Headline(text: String, modifier: Modifier = Modifier, size: TextUnit = 30.sp, align: TextAlign = TextAlign.Center) {
    val drop = with(LocalDensity.current) { 3.dp.toPx() }
    Text(
        text,
        modifier = modifier,
        fontSize = size,
        lineHeight = size * 1.15f,
        fontWeight = FontWeight.Bold,
        textAlign = align,
        style = LocalTextStyle.current.copy(shadow = Shadow(Palette.Grape.lighten(0.12f), Offset(0f, drop), 0f)),
    )
}

@Composable
private fun Chip(text: String, color: Color) {
    Box(Modifier.background(color.copy(alpha = 0.18f), Pill).border(1.dp, color.copy(alpha = 0.35f), Pill)) {
        Text(
            text,
            color = color,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun PartyDialog(title: String, text: String, confirm: String, dismiss: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF2B1C63),
        titleContentColor = Color.White,
        textContentColor = Color.White.copy(alpha = 0.8f),
        shape = RoundedCornerShape(28.dp),
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm, color = Palette.Pink, fontWeight = FontWeight.Bold, fontSize = 17.sp) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismiss, color = Palette.Aqua, fontWeight = FontWeight.Bold, fontSize = 17.sp) } },
    )
}

@Composable
private fun LanguagePicker(selected: Lang, onSelect: (Lang) -> Unit) {
    val sfx = LocalSfx.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Lang.entries.forEach { lang ->
            val on = lang == selected
            Row(
                Modifier
                    .weight(1f)
                    .background(if (on) Palette.Aqua.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f), Pill)
                    .border(2.dp, if (on) Palette.Aqua else Color.White.copy(alpha = 0.08f), Pill)
                    .clip(Pill)
                    .clickable { if (!on) sfx(Cue.TAP, 1.15f); onSelect(lang) }
                    .padding(horizontal = 8.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(lang.flag, fontSize = 17.sp)
                Spacer(Modifier.width(6.dp))
                Text(lang.label, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, fontSize = 13.sp, maxLines = 1)
            }
        }
    }
}

/** A label with a minus button, the current number and a plus button. */
@Composable
private fun Stepper(
    emoji: String,
    label: String,
    value: Int,
    canDecrease: Boolean,
    canIncrease: Boolean,
    onChange: (Int) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(emoji, fontSize = 22.sp)
        Spacer(Modifier.width(10.dp))
        Text(label, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        RoundButton("−", { onChange(-1) }, enabled = canDecrease, size = 38.dp, rate = 0.85f)
        // the number hops when it changes
        val hop = remember { Animatable(1f) }
        LaunchedEffect(value) {
            hop.snapTo(1.35f)
            hop.animateTo(1f, spring(0.4f, 500f))
        }
        Text(
            "$value",
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(42.dp).graphicsLayer { scaleX = hop.value; scaleY = hop.value },
        )
        RoundButton("+", { onChange(1) }, enabled = canIncrease, size = 38.dp, rate = 1.2f)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SetupScreen(
    state: UiState,
    onAdd: (String) -> Boolean,
    onRemove: (Int) -> Unit,
    onImpostors: (Int, Int) -> Unit,
    onLanguage: (Lang) -> Unit,
    onStart: () -> Unit,
    onRules: () -> Unit,
    onMusic: () -> Unit,
) {
    val t = LocalStrings.current
    val sfx = LocalSfx.current
    var name by remember { mutableStateOf("") }
    var nameError by remember { mutableStateOf<String?>(null) }
    val submit = {
        if (onAdd(name)) {
            sfx(Cue.POP, scaleRate(state.players.size))
            name = ""
            nameError = null
        } else if (name.isNotBlank()) {
            sfx(Cue.ERROR, 1f)
            nameError = if (state.players.size >= GameViewModel.MAX_PLAYERS) t.maxPlayers(GameViewModel.MAX_PLAYERS) else t.nameTaken
        }
    }
    val n = state.players.size
    val (undercover, mrWhite) = state.counts
    val maxImpostors = Dealer.maxImpostors(n)
    val impostors = undercover + mrWhite
    val canStart = n >= Dealer.MIN_PLAYERS

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Ghost(Modifier.size(96.dp))
            Spacer(Modifier.width(4.dp))
            Column(Modifier.weight(1f)) {
                Headline("Mr White", size = 38.sp, align = TextAlign.Start)
                Text(t.tagline, color = Palette.Lilac, fontSize = 14.sp, lineHeight = 17.sp)
            }
            Spacer(Modifier.width(6.dp))
            RoundButton(
                if (state.musicOn) "🎵" else "🔇", onMusic,
                Modifier.semantics { contentDescription = t.musicButton },
                color = if (state.musicOn) Palette.Aqua else Color(0xFF5A4E8C),
            )
            Spacer(Modifier.width(8.dp))
            RoundButton("?", onRules, Modifier.semantics { contentDescription = t.rulesButton }, color = Palette.Sun)
        }
        Spacer(Modifier.height(8.dp))
        LanguagePicker(state.lang, onLanguage)
        Spacer(Modifier.height(12.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it; nameError = null },
                isError = nameError != null,
                placeholder = { Text(t.whoIsPlaying, color = Color.White.copy(alpha = 0.5f)) },
                singleLine = true,
                shape = Pill,
                colors = fieldColors(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            PillButton(t.add, submit, enabled = name.isNotBlank(), color = Palette.Aqua, content = Palette.Ink, cue = null)
        }
        nameError?.let { Text(it, color = Palette.Pink, fontSize = 13.sp, modifier = Modifier.padding(start = 16.dp, top = 4.dp)) }
        Spacer(Modifier.height(10.dp))

        LazyVerticalGrid(
            GridCells.Fixed(2),
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(state.players, key = { _, p -> p }) { i, player ->
                // a new player pops into place
                val pop = remember { Animatable(0.5f) }
                LaunchedEffect(Unit) { pop.animateTo(1f, spring(0.45f, 420f)) }
                Panel(
                    Modifier
                        .animateItem()
                        .graphicsLayer { scaleX = pop.value; scaleY = pop.value },
                    tint = Palette.avatar(i),
                ) {
                    Row(Modifier.padding(start = 8.dp, top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Token(player, i, 38.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(player, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Box(
                            Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .clickable { sfx(Cue.REMOVE, 1f); onRemove(i) },
                            contentAlignment = Alignment.Center,
                        ) { Text("✕", color = Color.White.copy(alpha = 0.55f), fontSize = 15.sp) }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Panel(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Stepper(
                    emoji = "🕵️",
                    label = t.undercover,
                    value = undercover,
                    canDecrease = canStart && undercover > 0 && impostors > 1,
                    canIncrease = canStart && impostors < maxImpostors,
                    onChange = { onImpostors(it, 0) },
                )
                Stepper(
                    emoji = "👻",
                    label = t.mrWhiteLabel,
                    value = mrWhite,
                    canDecrease = canStart && mrWhite > 0 && impostors > 1,
                    canIncrease = canStart && impostors < maxImpostors,
                    onChange = { onImpostors(0, it) },
                )
                Text(t.majorityHint, fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
            }
        }
        Spacer(Modifier.height(10.dp))

        if (canStart) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (mrWhite > 0) Chip("👻 ${t.mrWhiteChip(mrWhite)}", Palette.Lilac)
                if (undercover > 0) Chip("🕵️ ${t.undercoverChip(undercover)}", Palette.Coral)
                Chip("🙂 ${t.civiliansChip(n - impostors)}", Palette.Mint)
            }
        } else {
            Text(t.addAtLeast(Dealer.MIN_PLAYERS), color = Palette.Lilac)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "🔊 ${t.volumeHint}",
            fontSize = 12.sp,
            color = Color.White.copy(alpha = 0.6f),
        )
        Spacer(Modifier.height(10.dp))
        PillButton("🃏  ${t.dealCards}", onStart, Modifier.fillMaxWidth(), enabled = canStart, cue = null, fontSize = 21.sp)
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Palette.Aqua,
    unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
    focusedContainerColor = Color.White.copy(alpha = 0.07f),
    unfocusedContainerColor = Color.White.copy(alpha = 0.07f),
    errorContainerColor = Color.White.copy(alpha = 0.07f),
    errorBorderColor = Palette.Pink,
    cursorColor = Palette.Aqua,
)

/**
 * One card at a time, on top of the deck still to be dealt. It lies face down with its owner's name under it;
 * tapping flips it. "Pass to ..." only appears once the card has been looked at and turned back over.
 */
@Composable
private fun CardScreen(state: UiState, onFlip: () -> Unit, onHide: () -> Unit, onNext: () -> Unit) {
    val t = LocalStrings.current
    val index = state.order.getOrNull(state.position) ?: return
    val assignment = state.deal.getOrNull(index) ?: return
    val seenThis = index in state.seen
    val nextName = if (state.onLastCard) null else state.deal[state.order[state.position + 1]].player
    val cardSize = Modifier
        .padding(top = 12.dp, bottom = 26.dp)
        .aspectRatio(0.7f, matchHeightConstraintsFirst = true)

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        DealProgress(state.position, state.order.size)
        Spacer(Modifier.height(4.dp))
        Text(t.cardOf(state.position + 1, state.deal.size), color = Palette.Sun, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)

        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            // the cards still to be dealt, under the one on top
            val waiting = min(state.order.size - 1 - state.position, 3)
            Box(cardSize) {
                for (k in waiting downTo 1) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .graphicsLayer {
                                translationY = k * 7.dp.toPx()
                                rotationZ = if (k % 2 == 0) -1.2f * k else 1.2f * k
                                scaleX = 1f - 0.02f * k
                            }
                            .background(Brush.linearGradient(listOf(Palette.Grape.darken(0.3f), Palette.Ink)), CardShape)
                            .border(1.5.dp, Color.White.copy(alpha = 0.16f), CardShape)
                    )
                }
            }
            // A new composition per card, so the flip state never carries over to the next player.
            AnimatedContent(
                targetState = state.position,
                transitionSpec = {
                    (slideInHorizontally(spring(0.8f, 260f)) { it } + fadeIn(tween(150))) togetherWith
                        (slideOutHorizontally(tween(280)) { -it } + fadeOut(tween(240))) using SizeTransform(clip = false)
                },
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize(),
                label = "card",
            ) { position ->
                val cardIndex = state.order.getOrNull(position) ?: return@AnimatedContent
                val card = state.deal.getOrNull(cardIndex) ?: return@AnimatedContent
                val current = position == state.position
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    FlipCard(
                        up = current && state.cardUp,
                        nudge = current && cardIndex !in state.seen,
                        onTap = { if (current) onFlip() },
                        modifier = cardSize,
                        back = { CardBackFace(cardIndex) },
                        front = { CardFrontFace(card) },
                    )
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Token(assignment.player, index, 46.dp)
            Spacer(Modifier.width(12.dp))
            Headline(assignment.player, Modifier.weight(1f, fill = false), size = 28.sp)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            when {
                state.cardUp -> t.memorize
                seenThis -> t.hiddenPass
                else -> t.tapToFlip(assignment.player)
            },
            color = Palette.Lilac,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(68.dp), contentAlignment = Alignment.Center) {
            when {
                state.cardUp -> PillButton(t.hideCard, onHide, Modifier.fillMaxWidth(), color = Palette.Aqua, content = Palette.Ink, cue = null)
                seenThis -> PillButton(
                    if (nextName != null) t.passTo(nextName) else t.startDiscussion,
                    onNext,
                    Modifier.fillMaxWidth(),
                    cue = null,
                )
            }
        }
    }
}

/** One dot per card: dealt, on the table now (pulsing), still in the deck. */
@Composable
private fun DealProgress(position: Int, total: Int) {
    val time = rememberTime()
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(16.dp)) {
        repeat(total) { i ->
            Box(
                Modifier
                    .size(9.dp)
                    .graphicsLayer {
                        val s = if (i == position) 1.25f + 0.2f * sin(time.value * 5f) else 1f
                        scaleX = s; scaleY = s
                    }
                    .background(
                        when {
                            i < position -> Palette.Sun
                            i == position -> Palette.Aqua
                            else -> Color.White.copy(alpha = 0.2f)
                        },
                        CircleShape,
                    )
            )
        }
    }
}

/**
 * A card that flips around its vertical axis in perspective. It leans with the phone, lifts off the table while it
 * turns, and a sheen runs over it. The front is only composed once the card has turned past its edge.
 *
 * [nudge] makes a card that nobody has looked at yet sway a little; [shake] makes it tremble (the drum roll).
 */
@Composable
private fun FlipCard(
    up: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    nudge: Boolean = false,
    shake: Boolean = false,
    back: @Composable () -> Unit,
    front: @Composable () -> Unit,
) {
    val rotation = animateFloatAsState(
        targetValue = if (up) 180f else 0f,
        animationSpec = spring(0.62f, 170f),
        label = "flip",
    )
    val pastEdge by remember { derivedStateOf { rotation.value > 90f } }
    val tilt = LocalTilt.current
    val time = rememberTime()
    Box(modifier) {
        // the shadow the card leaves on the table: smaller and fainter while the card is lifted
        Box(
            Modifier.matchParentSize().drawBehind {
                val lift = sin(rotation.value.coerceIn(0f, 180f) / 180f * PI.toFloat())
                val w = size.width * (0.9f - 0.2f * lift)
                val centre = Offset(size.width / 2f, size.height * 1.02f)
                drawOval(
                    Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.45f - 0.2f * lift), Color.Transparent), centre, w / 2f),
                    Offset(centre.x - w / 2f, centre.y - size.height * 0.035f),
                    Size(w, size.height * 0.07f),
                )
            }
        )
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer {
                    val lift = sin(rotation.value.coerceIn(0f, 180f) / 180f * PI.toFloat())
                    val lean = tilt.value
                    rotationY = rotation.value + lean.x * 9f
                    rotationX = -lean.y * 7f
                    rotationZ = when {
                        shake -> 2.4f * sin(time.value * 41f)
                        nudge -> 1.3f * sin(time.value * 1.8f)
                        else -> 0f
                    }
                    val s = 1f + 0.05f * lift + if (shake) 0.03f * sin(time.value * 9f) else 0f
                    scaleX = s
                    scaleY = s
                    translationY = -10.dp.toPx() * lift
                    cameraDistance = 14f * density
                    shape = CardShape
                    clip = true
                }
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onTap),
        ) {
            // Gate on `up` too: hiding must be instant, not after the spring has swung past the edge.
            // Past the edge the face is turned round once more, so it never shows mirrored.
            Box(Modifier.fillMaxSize().graphicsLayer { rotationY = if (pastEdge) 180f else 0f }) {
                if (up && pastEdge) front() else back()
            }
            Box(
                Modifier.matchParentSize().drawBehind {
                    val sweep = (time.value * 0.16f + rotation.value / 180f + tilt.value.x * 0.4f).mod(1.5f)
                    val x = size.width * (-0.5f + 2f * sweep)
                    drawRect(
                        Brush.linearGradient(
                            0f to Color.Transparent, 0.5f to Color.White.copy(alpha = 0.16f), 1f to Color.Transparent,
                            start = Offset(x - size.width * 0.28f, 0f),
                            end = Offset(x + size.width * 0.28f, size.height * 0.45f),
                        )
                    )
                }
            )
        }
    }
}

@Composable
private fun CardBackFace(index: Int, wordmark: Boolean = true) {
    val color = Palette.avatar(index)
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(listOf(Palette.Grape, Palette.Ink)))
            .drawBehind {
                // a lattice of little diamonds, and a dashed frame like a playing card's
                val step = 30.dp.toPx()
                val d = 4.dp.toPx()
                var row = 0
                var y = step / 2f
                while (y < size.height) {
                    var x = if (row % 2 == 0) step / 2f else step
                    while (x < size.width) {
                        rotate(45f, Offset(x, y)) { drawRect(Color.White.copy(alpha = 0.055f), Offset(x - d, y - d), Size(d * 2, d * 2)) }
                        x += step
                    }
                    y += step / 2f
                    row++
                }
                val inset = 13.dp.toPx()
                drawRoundRect(
                    color.copy(alpha = 0.45f),
                    Offset(inset, inset),
                    Size(size.width - inset * 2, size.height - inset * 2),
                    CornerRadius(19.dp.toPx()),
                    style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 6.dp.toPx()))),
                )
            }
            .border(3.dp, color, CardShape),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Ghost(Modifier.fillMaxWidth(0.62f))
            Text("?", fontSize = 60.sp, fontWeight = FontWeight.Bold, color = color)
        }
        if (wordmark) Text(
            "MR WHITE",
            color = color.copy(alpha = 0.6f),
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            letterSpacing = 4.sp,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp),
        )
    }
}

/** Same look for every role, so a glance from the side reveals nothing. */
@Composable
private fun CardFrontFace(assignment: Assignment) {
    val t = LocalStrings.current
    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(listOf(Palette.Grape, Palette.Pink)))
            .drawBehind {
                val inset = 13.dp.toPx()
                drawRoundRect(
                    Color.White.copy(alpha = 0.3f),
                    Offset(inset, inset),
                    Size(size.width - inset * 2, size.height - inset * 2),
                    CornerRadius(19.dp.toPx()),
                    style = Stroke(1.5.dp.toPx()),
                )
            }
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (assignment.word != null) {
            Text(t.yourWord, color = Color.White.copy(alpha = 0.75f), fontWeight = FontWeight.SemiBold, letterSpacing = 3.sp)
            Spacer(Modifier.height(8.dp))
            Text(
                assignment.word,
                color = Color.White,
                fontSize = when {
                    assignment.word.length > 14 -> 24.sp
                    assignment.word.length > 11 -> 28.sp
                    assignment.word.length > 7 -> 32.sp
                    else -> 46.sp
                },
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
        } else {
            Ghost(Modifier.size(110.dp))
            Spacer(Modifier.height(4.dp))
            Text(t.youAre, color = Color.White.copy(alpha = 0.75f), fontWeight = FontWeight.SemiBold, letterSpacing = 3.sp)
            Text(t.mrWhiteRole, color = Color.White, fontSize = 42.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Text(
                t.noWordForYou,
                color = Color.White.copy(alpha = 0.8f),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun DiscussionScreen(state: UiState, onStartVoting: () -> Unit, onRules: () -> Unit) {
    val t = LocalStrings.current
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Headline(if (state.round == 1) t.whoIsGhost else t.round(state.round), size = 32.sp)
        Spacer(Modifier.height(4.dp))
        Text(
            t.discussHint,
            color = Palette.Lilac,
            textAlign = TextAlign.Center,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.weight(1f, fill = false), contentAlignment = Alignment.Center) { RoundTable(state) }
            Spacer(Modifier.height(8.dp))
            Chip("🎙️ ${t.speaksFirst(state.firstSpeaker)}", Palette.Sun)
        }
        Spacer(Modifier.height(16.dp))
        PillButton("🗳️  ${t.startVoting}", onStartVoting, Modifier.fillMaxWidth(), cue = null)
        TextButton(onClick = onRules) { Text("📖 ${t.rulesButton}", color = Palette.Aqua, fontWeight = FontWeight.SemiBold) }
    }
}

/**
 * The table seen from a little above, with every player's token around it and the ghost in the middle.
 * Players at the back are drawn smaller; those voted out fade; the one who speaks first holds the microphone.
 */
@Composable
private fun RoundTable(state: UiState) {
    val n = state.deal.size
    if (n == 0) return
    val speaker = state.deal.indexOfFirst { it.player == state.firstSpeaker }
    val time = rememberTime()
    val tokenSize = when {
        n <= 6 -> 54.dp
        n <= 9 -> 46.dp
        n <= 13 -> 38.dp
        else -> 31.dp
    }
    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f / 0.92f)) {
        val w = maxWidth
        val cx = w / 2
        val cy = maxHeight * 0.48f
        Canvas(Modifier.matchParentSize()) {
            val c = Offset(size.width / 2f, size.height * 0.50f)
            val rx = size.width * 0.30f
            val ry = size.width * 0.155f
            val thick = size.width * 0.035f
            fun oval(centre: Offset, a: Float, b: Float) = Offset(centre.x - a, centre.y - b) to Size(a * 2, b * 2)
            val floor = c + Offset(0f, thick + size.width * 0.05f)
            oval(floor, rx * 1.12f, ry * 0.95f).let { (o, s) ->
                drawOval(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.42f), Color.Transparent), floor, rx * 1.12f), o, s)
            }
            val side = Palette.Grape.darken(0.55f)
            oval(c + Offset(0f, thick), rx, ry).let { (o, s) -> drawOval(side, o, s) }
            drawRect(side, Offset(c.x - rx, c.y), Size(rx * 2, thick))
            oval(c, rx, ry).let { (o, s) ->
                drawOval(Brush.radialGradient(listOf(Palette.Grape.lighten(0.22f), Palette.Grape, Palette.Violet), c - Offset(0f, ry * 0.3f), rx), o, s)
                drawOval(Palette.Sun.copy(alpha = 0.6f), o, s, style = Stroke(2.5.dp.toPx()))
            }
            oval(c, rx * 0.8f, ry * 0.8f).let { (o, s) -> drawOval(Color.White.copy(alpha = 0.08f), o, s, style = Stroke(1.dp.toPx())) }
        }

        val seats = (0 until n).map { i ->
            val angle = TWO_PI * i / n + PI.toFloat() / 2f
            Triple(i, cos(angle), sin(angle))
        }.sortedBy { it.third }

        @Composable
        fun Seat(i: Int, dx: Float, dy: Float) {
            val alive = i in state.alive
            val scale = 0.82f + 0.09f * (dy + 1f)
            val seatWidth = tokenSize * 1.9f
            Column(
                Modifier
                    .width(seatWidth)
                    .offset(x = cx + w * 0.40f * dx - seatWidth / 2, y = cy + w * 0.29f * dy - tokenSize / 2)
                    .graphicsLayer {
                        scaleX = scale; scaleY = scale
                        alpha = if (alive) 1f else 0.28f
                        if (i == speaker && alive) translationY = -3.dp.toPx() * (1f + sin(time.value * 4f))
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (i == speaker && alive) {
                        Box(
                            Modifier.size(tokenSize).drawBehind {
                                val pulse = (time.value * 0.8f).mod(1f)
                                drawCircle(Palette.Sun.copy(alpha = 0.7f * (1f - pulse)), size.minDimension * (0.5f + 0.35f * pulse), style = Stroke(3.dp.toPx()))
                            }
                        )
                    }
                    Token(state.deal[i].player, i, tokenSize)
                    if (i == speaker && alive) {
                        Text("🎙️", fontSize = (tokenSize.value * 0.42f).sp, modifier = Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-8).dp))
                    }
                }
                if (n <= 12) {
                    Text(
                        state.deal[i].player,
                        fontSize = 12.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = Color.White.copy(alpha = 0.92f),
                    )
                }
            }
        }

        seats.filter { it.third < 0f }.forEach { (i, dx, dy) -> Seat(i, dx, dy) }
        Ghost(Modifier.size(w * 0.25f).offset(x = cx - w * 0.125f, y = maxHeight * 0.50f - w * 0.225f))
        seats.filter { it.third >= 0f }.forEach { (i, dx, dy) -> Seat(i, dx, dy) }
    }
}

/** The group counts the votes out loud; one person taps the player who got the most. */
@Composable
private fun VoteScreen(state: UiState, onVote: (Int) -> Unit) {
    val t = LocalStrings.current
    val sfx = LocalSfx.current
    var selected by rememberSaveable { mutableIntStateOf(-1) }
    var confirm by remember { mutableStateOf(false) }
    val candidates = state.alive.sorted()

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Headline(t.timeToVote, Modifier.padding(horizontal = 8.dp), size = 32.sp, align = TextAlign.Start)
        Text(t.voteHint, color = Palette.Lilac, modifier = Modifier.padding(horizontal = 8.dp))
        Spacer(Modifier.height(14.dp))
        LazyVerticalGrid(
            GridCells.Fixed(2),
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
        ) {
            items(candidates, key = { it }) { i ->
                val picked = i == selected
                val lift = animateFloatAsState(if (picked) 1f else 0f, spring(0.5f, 420f), label = "pick")
                Box(
                    Modifier
                        .graphicsLayer {
                            val s = 1f + 0.05f * lift.value
                            scaleX = s; scaleY = s
                            translationY = -4.dp.toPx() * lift.value
                            rotationZ = -1.5f * lift.value
                        }
                        .background(if (picked) Palette.Aqua.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.08f), Soft)
                        .border(2.dp, if (picked) Palette.Aqua else Color.White.copy(alpha = 0.10f), Soft)
                        .clip(Soft)
                        .clickable {
                            if (!picked) sfx(Cue.SELECT, scaleRate(candidates.indexOf(i)))
                            selected = i
                        },
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Token(state.deal[i].player, i, 58.dp)
                        Spacer(Modifier.height(8.dp))
                        Text(state.deal[i].player, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (picked) Text("🗳️", fontSize = 22.sp, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        PillButton(
            if (selected in candidates) t.voteOut(state.deal[selected].player) else t.pickPlayer,
            { confirm = true },
            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            enabled = selected in candidates,
        )
    }

    if (confirm && selected in candidates) {
        PartyDialog(
            title = t.voteOutQuestion(state.deal[selected].player),
            text = t.cantUndo,
            confirm = t.voteOutConfirm,
            dismiss = t.cancel,
            onConfirm = { confirm = false; onVote(selected) },
            onDismiss = { confirm = false },
        )
    }
}

/**
 * The vote's result. The player's card trembles through a drum roll and then turns over: it says only whether the
 * player was Mr White. Mr White then gets one guess at the Civilians' word.
 */
@Composable
private fun ResultScreen(state: UiState, onGuess: (String) -> Unit, onContinue: () -> Unit) {
    val t = LocalStrings.current
    val sfx = LocalSfx.current
    val view = LocalView.current
    val index = state.eliminated ?: return
    val out = state.deal.getOrNull(index) ?: return
    val isMrWhite = out.role == Role.MR_WHITE
    var guess by remember { mutableStateOf("") }
    var revealed by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!revealed) {
            delay(DRUMROLL_MS)
            revealed = true
            sfx(if (isMrWhite) Cue.CAUGHT else Cue.OUT, 1f)
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            FlipCard(
                up = revealed,
                onTap = {},
                shake = !revealed,
                modifier = Modifier.width(210.dp).aspectRatio(0.74f),
                back = { CardBackFace(index, wordmark = false) },
                front = { RevealFace(isMrWhite) },
            )
            Spacer(Modifier.height(28.dp))
            if (!revealed) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Token(out.player, index, 40.dp)
                    Spacer(Modifier.width(10.dp))
                    Headline(out.player, Modifier.weight(1f, fill = false), size = 26.sp)
                }
                Spacer(Modifier.height(10.dp))
                Text("🥁", fontSize = 34.sp)
            }
            AnimatedVisibility(revealed, enter = fadeIn(tween(300)) + expandVertically(tween(300))) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(8.dp))
                    if (isMrWhite) {
                        Headline(t.wasMrWhite(out.player), size = 28.sp)
                        Spacer(Modifier.height(14.dp))
                        when (state.guess) {
                            Guess.PENDING -> {
                                Text(
                                    t.lastChance(out.player),
                                    color = Palette.Lilac,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(Modifier.height(14.dp))
                                OutlinedTextField(
                                    value = guess,
                                    onValueChange = { guess = it },
                                    placeholder = { Text(t.secretWordHint, color = Color.White.copy(alpha = 0.5f)) },
                                    singleLine = true,
                                    shape = Pill,
                                    colors = fieldColors(),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = { if (guess.isNotBlank()) onGuess(guess) }),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(12.dp))
                                PillButton(t.guess, { onGuess(guess) }, Modifier.fillMaxWidth(), enabled = guess.isNotBlank(), color = Palette.Aqua, content = Palette.Ink, cue = null)
                                TextButton(onClick = { onGuess("") }) { Text(t.noIdea, color = Palette.Aqua, fontWeight = FontWeight.SemiBold) }
                            }
                            Guess.CORRECT -> {
                                Text("🎉 ${t.guessRight(state.lastGuess)}", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                                Spacer(Modifier.height(6.dp))
                                Text(t.mrWhiteSteals, color = Palette.Lilac)
                            }
                            else -> {
                                Text(
                                    if (state.lastGuess.isBlank()) t.noGuess else t.guessWrong(state.lastGuess),
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(Modifier.height(6.dp))
                                // The word stays secret while the game goes on, or the Undercover would learn it.
                                if (state.winner != null) Text(t.wordWas(state.civilianWord), color = Palette.Lilac)
                            }
                        }
                    } else {
                        Headline(t.wasNotMrWhite(out.player), size = 28.sp)
                        Spacer(Modifier.height(8.dp))
                        Text(t.huntContinues, color = Palette.Lilac)
                    }

                    if (state.guess != Guess.PENDING) {
                        Spacer(Modifier.height(26.dp))
                        PillButton(if (state.winner != null) t.seeResults else t.nextRound, onContinue, Modifier.fillMaxWidth(), cue = null)
                    }
                }
            }
        }
        if (state.guess == Guess.CORRECT) Confetti(Modifier.matchParentSize())
    }
}

/** The face of the result card: the ghost, caught; or the ghost crossed out. No words, the title under it says it. */
@Composable
private fun RevealFace(isMrWhite: Boolean) {
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    if (isMrWhite) listOf(Palette.Grape, Palette.Lilac) else listOf(Color(0xFF1F5A63), Color(0xFF2F8F7A))
                )
            )
            .border(3.dp, Color.White.copy(alpha = 0.55f), CardShape),
        contentAlignment = Alignment.Center,
    ) {
        if (isMrWhite) {
            Ghost(Modifier.fillMaxWidth(0.86f), mood = 1f)
        } else {
            Ghost(Modifier.fillMaxWidth(0.8f).graphicsLayer { alpha = 0.4f })
            Text("✕", fontSize = 110.sp, fontWeight = FontWeight.Bold, color = Palette.Pink)
        }
    }
}

@Composable
private fun GameOverScreen(state: UiState, onNewRound: () -> Unit, onSetup: () -> Unit) {
    val t = LocalStrings.current
    val sfx = LocalSfx.current
    val time = rememberTime()
    val title = when (state.winner) {
        Winner.CIVILIANS -> t.civiliansWin
        Winner.MR_WHITE -> t.mrWhiteWins
        else -> t.impostorsWin
    }
    // the roles turn over one by one, each on a higher note
    var shown by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        if (shown < state.deal.size) delay(1100)
        while (shown < state.deal.size) {
            shown++
            sfx(Cue.TICK, scaleRate(shown))
            delay(190)
        }
    }
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (state.winner) {
                Winner.CIVILIANS -> Text(
                    "🏆", fontSize = 76.sp,
                    modifier = Modifier.graphicsLayer {
                        translationY = -6.dp.toPx() * sin(time.value * 3f)
                        rotationZ = 5f * sin(time.value * 1.5f)
                    },
                )
                Winner.MR_WHITE -> Ghost(Modifier.size(132.dp), mood = 1f)
                else -> Ghost(Modifier.size(132.dp), body = Palette.Coral.lighten(0.5f), rim = Palette.Pink, mood = 1f)
            }
            Headline(title, size = 34.sp)
            Spacer(Modifier.height(14.dp))
            state.pair?.let { pair ->
                val civilianWord = state.civilianWord
                val otherWord = if (pair.common == civilianWord) pair.odd else pair.common
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    WordCard(civilianWord, t.civilian, Palette.Mint, -4f, Modifier.weight(1f))
                    if (state.deal.any { it.role == Role.UNDERCOVER }) WordCard(otherWord, t.undercoverRole, Palette.Coral, 4f, Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(18.dp))
            state.deal.forEachIndexed { i, a ->
                val turn = animateFloatAsState(if (i < shown) 1f else 0f, spring(0.6f, 260f), label = "role")
                Panel(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .graphicsLayer {
                            alpha = turn.value.coerceIn(0f, 1f)
                            rotationX = (1f - turn.value) * 80f
                            cameraDistance = 12f * density
                        },
                    tint = roleColor(a.role),
                ) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Token(a.player, i, 38.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.player, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                (a.word ?: t.noWord) + if (i in state.alive) "" else "  ·  ${t.votedOut}",
                                fontSize = 13.sp,
                                color = Color.White.copy(alpha = 0.65f),
                            )
                        }
                        Chip("${roleEmoji(a.role)} ${t.roleName(a.role)}", roleColor(a.role))
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
            PillButton("🃏  ${t.newRound}", onNewRound, Modifier.fillMaxWidth(), cue = null)
            TextButton(onClick = onSetup) { Text(t.editPlayers, color = Palette.Aqua, fontWeight = FontWeight.SemiBold) }
        }
        Confetti(
            Modifier.matchParentSize(),
            colors = when (state.winner) {
                Winner.CIVILIANS -> Palette.avatars
                Winner.MR_WHITE -> listOf(Color.White, Palette.Lilac, Palette.Aqua)
                else -> listOf(Palette.Coral, Palette.Pink, Palette.Sun)
            },
        )
    }
}

/** One of the two secret words, shown as a small tilted card at the end of the game. */
@Composable
private fun WordCard(word: String, label: String, color: Color, tilt: Float, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .graphicsLayer { rotationZ = tilt }
            .background(Brush.linearGradient(listOf(color.darken(0.62f), color.darken(0.4f))), shape)
            .border(2.dp, color, shape)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label.uppercase(), color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp, maxLines = 1)
        Text(word, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** The rules of the game, in the chosen language. Opened from the setup and discussion screens. */
@Composable
private fun RulesScreen(onBack: () -> Unit) {
    val t = LocalStrings.current
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundButton("←", onBack, Modifier.semantics { contentDescription = t.back })
            Spacer(Modifier.width(14.dp))
            Headline("📖 ${t.rulesTitle}", size = 32.sp, align = TextAlign.Start)
        }
        Spacer(Modifier.height(14.dp))
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            t.rulesSections.forEach { section ->
                Panel(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${section.emoji}  ${section.title}", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Palette.Sun)
                        section.lines.forEach { line ->
                            Row {
                                Text("•", color = Palette.Lilac, modifier = Modifier.width(18.dp))
                                Text(line, color = Color.White.copy(alpha = 0.9f))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** How long the drum roll holds the result back. */
private const val DRUMROLL_MS = 1900L
