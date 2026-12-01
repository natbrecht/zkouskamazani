package com.nathan.blursweep.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.os.Build
import android.util.LruCache
import android.util.Size
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nathan.blursweep.MainViewModel
import com.nathan.blursweep.ReviewMode
import com.nathan.blursweep.UiState
import com.nathan.blursweep.analysis.Tuner
import com.nathan.blursweep.data.Burst
import com.nathan.blursweep.data.Photo
import com.nathan.blursweep.ui.theme.AccentRed
import com.nathan.blursweep.ui.theme.AccentRedBorder
import com.nathan.blursweep.ui.theme.BgObsidian
import com.nathan.blursweep.ui.theme.CardSelected
import com.nathan.blursweep.ui.theme.CardSurface
import com.nathan.blursweep.ui.theme.DarkButtonBackground
import com.nathan.blursweep.ui.theme.DarkCardBorder
import com.nathan.blursweep.ui.theme.DarkSurfaceElevated
import com.nathan.blursweep.ui.theme.GoldBorderBrush
import com.nathan.blursweep.ui.theme.GoldDark
import com.nathan.blursweep.ui.theme.GoldDeep
import com.nathan.blursweep.ui.theme.GoldHorizontalBrush
import com.nathan.blursweep.ui.theme.GoldLight
import com.nathan.blursweep.ui.theme.GoldLinearBrush
import com.nathan.blursweep.ui.theme.GoldMain
import com.nathan.blursweep.ui.theme.GoldSubtleBorderBrush
import com.nathan.blursweep.ui.theme.TextCream
import com.nathan.blursweep.ui.theme.TextDim
import com.nathan.blursweep.ui.theme.TextGold
import com.nathan.blursweep.ui.theme.TextMuted
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun hasPermission(c: Context): Boolean {
  val p = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
  return ContextCompat.checkSelfPermission(c, p) == PackageManager.PERMISSION_GRANTED
}

@Composable
fun GoldCard(
  modifier: Modifier = Modifier,
  highlighted: Boolean = false,
  content: @Composable () -> Unit,
) {
  val shape = RoundedCornerShape(18.dp)
  Box(
    modifier = modifier
      .clip(shape)
      .background(if (highlighted) CardSelected else CardSurface)
      .border(BorderStroke(if (highlighted) 1.5.dp else 1.dp, if (highlighted) GoldBorderBrush else GoldSubtleBorderBrush), shape),
  ) {
    content()
  }
}

@Composable
fun CapsuleButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  isPrimary: Boolean = true,
  isDanger: Boolean = false,
  fontSize: TextUnit = 14.sp,
  height: Dp = 54.dp,
  shapeRadius: Dp = 16.dp,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val isPressed by interactionSource.collectIsPressedAsState()
  val scale by animateFloatAsState(targetValue = if (isPressed && enabled) 0.965f else 1.0f, label = "buttonScale")

  val shape = RoundedCornerShape(shapeRadius)
  val borderBrush = when {
    isDanger -> AccentRedBorder
    isPrimary -> GoldBorderBrush
    else -> GoldSubtleBorderBrush
  }
  val borderWidth = if (isPrimary || isDanger) 1.6.dp else 1.1.dp
  val bg = when {
    isPressed && enabled -> DarkSurfaceElevated
    isPrimary -> Color(0xFF141005)
    else -> DarkButtonBackground
  }
  val textColor = when {
    isDanger -> Color(0xFFFF8A8A)
    isPrimary -> TextGold
    else -> TextCream
  }

  Box(
    contentAlignment = Alignment.Center,
    modifier = modifier
      .scale(scale)
      .alpha(if (enabled) 1f else 0.42f)
      .height(height)
      .clip(shape)
      .background(bg)
      .border(BorderStroke(borderWidth, borderBrush), shape)
      .clickable(
        enabled = enabled,
        interactionSource = interactionSource,
        indication = null,
        onClick = onClick,
      )
      .padding(horizontal = 16.dp),
  ) {
    Text(
      text = text.uppercase(),
      fontSize = fontSize,
      fontWeight = FontWeight.Bold,
      letterSpacing = 1.6.sp,
      color = textColor,
      textAlign = TextAlign.Center,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
fun App(vm: MainViewModel) {
  val ctx = LocalContext.current
  var granted by remember { mutableStateOf(hasPermission(ctx)) }
  val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted = hasPermission(ctx) }
  val trashLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
    vm.onTrashResult(it.resultCode == Activity.RESULT_OK)
  }
  LaunchedEffect(Unit) { vm.trashEvents.collect { trashLauncher.launch(IntentSenderRequest.Builder(it).build()) } }
  LaunchedEffect(granted) { if (granted) vm.scan() }

  val s by vm.state.collectAsStateWithLifecycle()

  DisposableEffect(s.scanning) {
    val w = (ctx as? Activity)?.window
    if (s.scanning) w?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    onDispose { w?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
  }

  Surface(Modifier.fillMaxSize().background(BgObsidian).safeDrawingPadding(), color = BgObsidian) {
    when {
      !granted -> PermissionScreen {
        val perms = if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES) else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        permLauncher.launch(perms)
      }
      s.reviewing -> ReviewScreen(s, vm)
      else -> HomeScreen(s, vm)
    }
  }
}

@Composable
private fun PermissionScreen(onGrant: () -> Unit) {
  Column(
    Modifier.fillMaxSize().background(BgObsidian).padding(32.dp),
    Arrangement.Center,
    Alignment.CenterHorizontally,
  ) {
    CyclingLoader(Modifier.size(160.dp))
    Spacer(Modifier.height(24.dp))
    Text(
      "BLURSWEEP",
      style = TextStyle(brush = GoldLinearBrush, fontSize = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp),
    )
    Spacer(Modifier.height(12.dp))
    Text(
      "Needs access to your photos to hunt down blurry & blank shots. Everything runs across all CPU cores on this phone; nothing is uploaded.",
      textAlign = TextAlign.Center,
      color = TextMuted,
      fontSize = 14.sp,
    )
    Spacer(Modifier.height(28.dp))
    CapsuleButton(text = "Allow Photo Access", onClick = onGrant, modifier = Modifier.fillMaxWidth())
  }
}

private fun sensitivityPercent(tau: Float) = ((tau - Tuner.MIN_TAU) / (Tuner.MAX_TAU - Tuner.MIN_TAU) * 100).toInt()

@Composable
private fun HomeScreen(s: UiState, vm: MainViewModel) {
  Column(
    Modifier.fillMaxSize().background(BgObsidian).verticalScroll(rememberScrollState()).padding(20.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Row(
      Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column {
        Text(
          "BLURSWEEP",
          style = TextStyle(brush = GoldLinearBrush, fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.5.sp),
        )
        Text(
          "MULTI-CORE PORTRAIT-AWARE SCANNER",
          color = TextMuted,
          fontSize = 11.sp,
          letterSpacing = 1.4.sp,
        )
      }
    }

    if (s.scanning) {
      val pct = if (s.total > 0) ((s.done * 100f) / s.total).toInt().coerceIn(0, 100) else 0
      val progress by animateFloatAsState(
        targetValue = if (s.total > 0) (s.done.toFloat() / s.total).coerceIn(0f, 1f) else 0f,
        animationSpec = tween(150),
        label = "scanProgress",
      )
      GoldCard(Modifier.fillMaxWidth(), highlighted = true) {
        Column(
          Modifier.fillMaxWidth().padding(24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          CyclingLoader(Modifier.size(165.dp))

          Text(
            text = if (s.total > 0) "$pct%" else "SCAN",
            style = TextStyle(
              brush = GoldLinearBrush,
              fontSize = 52.sp,
              fontWeight = FontWeight.Bold,
            ),
            modifier = Modifier.padding(top = 18.dp),
          )

          val telemetry = if (s.total == 0) {
            "INDEXING MEDIASTORE..."
          } else {
            buildString {
              append("ANALYSING   ·   ${s.done} / ${s.total}")
              if (s.photosPerSec > 0) append("   ·   ${s.photosPerSec}/S")
            }
          }
          Text(
            text = telemetry,
            style = TextStyle(
              brush = GoldLinearBrush,
              fontSize = 12.sp,
              fontWeight = FontWeight.Light,
              letterSpacing = 1.6.sp,
              textAlign = TextAlign.Center,
            ),
            modifier = Modifier.padding(top = 8.dp, bottom = 14.dp),
          )

          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height(20.dp)
              .clip(RoundedCornerShape(50))
              .background(Color(0xFF1A1505))
              .border(1.dp, GoldDark.copy(alpha = 0.55f), RoundedCornerShape(50)),
          ) {
            Box(
              modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(if (s.total > 0) progress else 0.25f)
                .clip(RoundedCornerShape(50))
                .background(GoldHorizontalBrush),
            )
          }
        }
      }
    } else {
      GoldCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
          ) {
            Text(
              "${s.stats.indexed}",
              style = TextStyle(brush = GoldLinearBrush, fontSize = 34.sp, fontWeight = FontWeight.Bold),
            )
            Text(
              "PHOTOS INDEXED",
              color = TextMuted,
              fontSize = 12.sp,
              letterSpacing = 1.4.sp,
              modifier = Modifier.padding(bottom = 6.dp),
            )
          }
          Text(
            "${s.stats.flagged} flagged blurry/blank  ·  ${s.stats.borderline} borderline  ·  ${s.stats.kept} kept by you",
            fontSize = 13.sp,
            color = TextCream.copy(alpha = 0.85f),
          )
          if (s.stats.blank > 0) {
            Text(
              "${s.stats.blank} blank dark/white frames ready to clean",
              fontSize = 12.sp,
              color = TextGold,
            )
          }
        }
      }
    }

    CapsuleButton(
      text = "Review ${s.stats.flagged} Blurry/Blank (+${s.stats.borderline} Borderline)",
      onClick = { vm.openReview(ReviewMode.Blurry) },
      enabled = !s.scanning && s.stats.flagged + s.stats.borderline > 0,
      isPrimary = true,
      modifier = Modifier.fillMaxWidth(),
      height = 58.dp,
    )

    CapsuleButton(
      text = "Clean Up Bursts (${s.stats.burstGroups} Bursts · ${s.stats.burstFrames} Shots)",
      onClick = { vm.openReview(ReviewMode.Bursts) },
      enabled = !s.scanning && s.stats.burstGroups > 0,
      isPrimary = false,
      modifier = Modifier.fillMaxWidth(),
      height = 52.dp,
    )

    GoldCard(Modifier.fillMaxWidth()) {
      Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text("SENSITIVITY", color = TextGold, fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 1.5.sp)
          Text(
            "${sensitivityPercent(s.tau)}%  (τ = %.2f)".format(s.tau),
            color = GoldLight,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
          )
        }
        Slider(
          value = s.tau,
          onValueChange = vm::setTau,
          valueRange = Tuner.MIN_TAU..Tuner.MAX_TAU,
          colors = SliderDefaults.colors(
            thumbColor = GoldMain,
            activeTrackColor = GoldMain,
            inactiveTrackColor = DarkCardBorder,
          ),
        )
        Text(
          "Higher = flags more photos (catches slight blur). Lower = only very blurry & blank frames. Uses a 4×4 tile grid so portraits with blurred backgrounds are judged by the sharp subject.",
          fontSize = 12.sp,
          color = TextMuted,
        )

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
          Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text("Auto-tune from my reviews", color = TextCream, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text("Photos you keep teach it to relax; borderline ones you trash teach it to tighten.", fontSize = 12.sp, color = TextMuted)
          }
          Switch(
            checked = s.autoTune,
            onCheckedChange = vm::setAutoTune,
            colors = SwitchDefaults.colors(
              checkedThumbColor = BgObsidian,
              checkedTrackColor = GoldMain,
              uncheckedThumbColor = TextMuted,
              uncheckedTrackColor = DarkSurfaceElevated,
              uncheckedBorderColor = DarkCardBorder,
            ),
          )
        }

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
          Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text("Camera roll only (DCIM)", color = TextCream, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text("Filters to DCIM without wiping the index. Screenshots are always skipped.", fontSize = 12.sp, color = TextMuted)
          }
          Switch(
            checked = s.cameraOnly,
            onCheckedChange = vm::setCameraOnly,
            colors = SwitchDefaults.colors(
              checkedThumbColor = BgObsidian,
              checkedTrackColor = GoldMain,
              uncheckedThumbColor = TextMuted,
              uncheckedTrackColor = DarkSurfaceElevated,
              uncheckedBorderColor = DarkCardBorder,
            ),
          )
        }
      }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      CapsuleButton(
        text = "Rescan New",
        onClick = vm::scan,
        enabled = !s.scanning,
        isPrimary = false,
        modifier = Modifier.weight(1f),
        height = 48.dp,
        fontSize = 12.sp,
      )
      CapsuleButton(
        text = "Forget Keeps (${s.stats.kept})",
        onClick = vm::resetKept,
        enabled = !s.scanning && s.stats.kept > 0,
        isPrimary = false,
        modifier = Modifier.weight(1f),
        height = 48.dp,
        fontSize = 12.sp,
      )
    }

    s.message?.let { m ->
      GoldCard(Modifier.fillMaxWidth(), highlighted = true) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
          Text(m, Modifier.weight(1f), color = GoldLight, fontSize = 13.sp)
          TextButton(onClick = vm::consumeMessage) { Text("OK", color = GoldMain, fontWeight = FontWeight.Bold) }
        }
      }
    }
  }
}

// ---------------- Review ----------------

private fun severity(p: Photo, tau: Float): String {
  if (p.blank == 1) return "blank dark"
  if (p.blank == 2) return "blank white"
  val d = tau - p.sharpness
  return when {
    d < -MainViewModel.BAND -> "sharp"
    d < 0 -> "borderline"
    d < 0.4 -> "slightly blurry"
    d < 0.9 -> "blurry"
    else -> "very blurry"
  }
}

private fun openInGallery(ctx: Context, p: Photo) {
  val i = Intent(Intent.ACTION_VIEW).setDataAndType(p.uri, "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  try {
    ctx.startActivity(i)
  } catch (_: Exception) {
    Toast.makeText(ctx, "No gallery app found", Toast.LENGTH_SHORT).show()
  }
}

@Composable
private fun ReviewScreen(s: UiState, vm: MainViewModel) {
  var viewer by remember { mutableStateOf<Photo?>(null) }
  BackHandler { if (viewer != null) viewer = null else if (!s.busy) vm.closeReview() }
  val flagged = s.singles.filter { it.blank > 0 || it.sharpness < s.reviewTau }
  val border = s.singles.filter { it.blank == 0 && it.sharpness >= s.reviewTau }
  val bursting = s.mode == ReviewMode.Bursts

  Box(Modifier.fillMaxSize().background(BgObsidian)) {
    Column(Modifier.fillMaxSize()) {
      Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        TextButton(onClick = vm::closeReview, enabled = !s.busy) {
          Text("‹ BACK", color = TextGold, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
        }
        Text(
          "${s.selected.size} SELECTED",
          Modifier.weight(1f),
          textAlign = TextAlign.Center,
          fontWeight = FontWeight.Bold,
          color = GoldLight,
          letterSpacing = 1.4.sp,
          fontSize = 14.sp,
        )
        TextButton(onClick = { if (s.selected.isEmpty()) vm.selectSuggested() else vm.selectNone() }) {
          Text(
            if (s.selected.isEmpty()) "SELECT SUGGESTED" else "NONE",
            color = TextGold,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
          )
        }
      }
      LazyVerticalGrid(
        GridCells.Fixed(3),
        Modifier.weight(1f).padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        if (s.bursts.isNotEmpty()) {
          item(span = { GridItemSpan(maxLineSpan) }, key = "h-bursts") {
            Text(
              if (bursting) "BURSTS (${s.bursts.size})  ·  ★ = SHARPEST FRAME (KEPT BY DEFAULT)"
              else "BURSTS & RAPID SEQUENCES (${s.bursts.size})  ·  ★ = SHARPEST FRAME",
              Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
              fontSize = 11.sp,
              color = TextGold,
              fontWeight = FontWeight.SemiBold,
              letterSpacing = 1.2.sp,
            )
          }
          items(s.bursts, key = { "b-" + it.frames.first().id }, span = { GridItemSpan(maxLineSpan) }) { b ->
            BurstCard(b, s, vm) { viewer = it }
          }
        }
        if (flagged.isNotEmpty()) {
          item(span = { GridItemSpan(maxLineSpan) }, key = "h-flagged") {
            Text(
              "FLAGGED BLURRY / BLANK (${flagged.size})  ·  TAP TO INSPECT, ✓ TO TOGGLE",
              Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
              fontSize = 11.sp,
              color = TextGold,
              fontWeight = FontWeight.SemiBold,
              letterSpacing = 1.2.sp,
            )
          }
          items(flagged, key = { it.id }) { p -> Tile(p, s, vm, Modifier.aspectRatio(1f), false) { viewer = p } }
        }
        if (border.isNotEmpty()) {
          item(span = { GridItemSpan(maxLineSpan) }, key = "h-border") {
            Text(
              "BORDERLINE (${border.size})  ·  OFF BY DEFAULT (TRASH BLURRY ONES TO TEACH)",
              Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
              fontSize = 11.sp,
              color = TextMuted,
              fontWeight = FontWeight.SemiBold,
              letterSpacing = 1.1.sp,
            )
          }
          items(border, key = { it.id }) { p -> Tile(p, s, vm, Modifier.aspectRatio(1f), false) { viewer = p } }
        }
      }
      Row(
        Modifier.fillMaxWidth().background(CardSurface).padding(10.dp).navigationBarsPadding(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        CapsuleButton(
          text = "Keep All",
          onClick = vm::keepAll,
          enabled = !s.busy,
          isPrimary = false,
          modifier = Modifier.weight(1f),
          height = 50.dp,
          fontSize = 13.sp,
        )
        CapsuleButton(
          text = "Trash (${s.selected.size})",
          onClick = vm::trashSelected,
          enabled = !s.busy && s.selected.isNotEmpty(),
          isPrimary = true,
          isDanger = true,
          modifier = Modifier.weight(1.8f),
          height = 50.dp,
          fontSize = 13.sp,
        )
      }
    }
    viewer?.let { start -> Viewer(s, vm, start) { viewer = null } }
  }
}

@Composable
private fun BurstCard(b: Burst, s: UiState, vm: MainViewModel, onOpen: (Photo) -> Unit) {
  val time = remember(b) {
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date(b.frames.first().taken))
  }
  GoldCard(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
          Text(
            "BURST  ·  ${b.frames.size} SHOTS  ·  ${b.frames.count { it.id in s.selected }} TO TRASH",
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            color = GoldLight,
            letterSpacing = 1.1.sp,
          )
          Text(time, fontSize = 11.sp, color = TextMuted)
        }
        TextButton(onClick = { vm.keepBestOnly(b) }) {
          Text("KEEP BEST ONLY", color = GoldMain, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        }
      }
      LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(b.frames, key = { it.id }) { p -> Tile(p, s, vm, Modifier.size(112.dp), p.id == b.bestId) { onOpen(p) } }
      }
    }
  }
}

@Composable
private fun Tile(p: Photo, s: UiState, vm: MainViewModel, modifier: Modifier, best: Boolean, onOpen: () -> Unit) {
  val sel = p.id in s.selected
  val shape = RoundedCornerShape(10.dp)
  Box(modifier.clip(shape).clickable(onClick = onOpen)) {
    Thumb(
      p,
      Modifier.fillMaxSize().then(
        when {
          sel -> Modifier.border(BorderStroke(2.5.dp, AccentRed), shape)
          best -> Modifier.border(BorderStroke(2.dp, GoldBorderBrush), shape)
          else -> Modifier.border(BorderStroke(0.8.dp, DarkCardBorder), shape)
        },
      ),
    )
    Text(
      (if (best) "★ " else "") + severity(p, s.reviewTau),
      Modifier
        .align(Alignment.BottomStart)
        .background(Color(0xCC050507), RoundedCornerShape(topEnd = 6.dp))
        .padding(horizontal = 5.dp, vertical = 2.dp),
      color = if (best) GoldMain else TextCream,
      fontSize = 10.sp,
      fontWeight = if (best) FontWeight.Bold else FontWeight.Normal,
    )
    Box(
      Modifier
        .align(Alignment.TopEnd)
        .padding(5.dp)
        .size(26.dp)
        .clip(CircleShape)
        .background(if (sel) AccentRed else Color(0xAA050507))
        .border(1.dp, if (sel) Color.Transparent else GoldDeep.copy(alpha = 0.6f), CircleShape)
        .clickable { vm.toggle(p.id) },
      contentAlignment = Alignment.Center,
    ) {
      Text(if (sel) "✓" else "", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
  }
}

private object ThumbCache : LruCache<Long, Bitmap>(160)

@Composable
private fun Thumb(p: Photo, modifier: Modifier) {
  val ctx = LocalContext.current
  val bmp by produceState<Bitmap?>(ThumbCache.get(p.id), p.id) {
    if (value == null) {
      value = withContext(Dispatchers.IO) {
        runCatching { ctx.contentResolver.loadThumbnail(p.uri, Size(360, 360), null) }.getOrNull()?.also { ThumbCache.put(p.id, it) }
      }
    }
  }
  bmp?.let { Image(it.asImageBitmap(), null, modifier, contentScale = ContentScale.Crop) } ?: Box(modifier.background(CardSurface))
}

@Composable
private fun Viewer(s: UiState, vm: MainViewModel, start: Photo, onClose: () -> Unit) {
  val ctx = LocalContext.current
  val list = s.reviewPhotos
  val pager = rememberPagerState(initialPage = list.indexOfFirst { it.id == start.id }.coerceAtLeast(0)) { list.size }
  var zoomed by remember { mutableStateOf(false) }
  Box(Modifier.fillMaxSize().background(BgObsidian)) {
    HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoomed, key = { list[it].id }) { i ->
      FullImage(list[i]) { zoomed = it }
    }
    val p = list.getOrNull(pager.currentPage)
    if (p != null) {
      val sel = p.id in s.selected
      val burstForPhoto = remember(p.id, s.bursts) { s.bursts.firstOrNull { b -> b.frames.any { it.id == p.id } } }
      Column(Modifier.align(Alignment.TopStart).background(Color(0xCC050507)).fillMaxWidth().padding(14.dp)) {
        val info = "${severity(p, s.reviewTau).uppercase()}   ·   SCORE %.2f (τ %.2f)".format(p.sharpness, s.reviewTau)
        val burstTag = burstForPhoto?.let { b ->
          val idx = b.frames.indexOfFirst { it.id == p.id } + 1
          "   ·   BURST $idx/${b.frames.size}" + if (p.id == b.bestId) " (★ BEST)" else ""
        } ?: ""
        Text(
          info + burstTag + if (sel) "   ·   TRASH" else "",
          color = if (sel) Color(0xFFFF8A8A) else GoldLight,
          fontSize = 12.sp,
          fontWeight = FontWeight.Bold,
          letterSpacing = 1.sp,
        )
        Text("${p.path}  ·  ${pager.currentPage + 1}/${list.size}", color = TextMuted, fontSize = 11.sp)
      }
      Row(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xDD050507)).padding(12.dp).navigationBarsPadding(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        CapsuleButton(text = "Close", onClick = onClose, isPrimary = false, modifier = Modifier.weight(1f), height = 46.dp, fontSize = 11.sp)
        CapsuleButton(text = "In Gallery", onClick = { openInGallery(ctx, p) }, isPrimary = false, modifier = Modifier.weight(1.3f), height = 46.dp, fontSize = 11.sp)
        CapsuleButton(text = "Keep", onClick = { vm.setSelected(p.id, false) }, enabled = sel, isPrimary = true, modifier = Modifier.weight(1f), height = 46.dp, fontSize = 11.sp)
        CapsuleButton(text = "Trash", onClick = { vm.setSelected(p.id, true) }, enabled = !sel, isDanger = true, modifier = Modifier.weight(1f), height = 46.dp, fontSize = 11.sp)
      }
    }
  }
}

@Composable
private fun FullImage(p: Photo, onZoom: (Boolean) -> Unit) {
  val ctx = LocalContext.current
  val bmp by produceState<Bitmap?>(null, p.id) {
    value = withContext(Dispatchers.IO) {
      runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, p.uri)) { d, info, _ ->
          val m = maxOf(info.size.width, info.size.height)
          if (m > 3000) { val k = 3000f / m; d.setTargetSize((info.size.width * k).toInt(), (info.size.height * k).toInt()) }
        }
      }.getOrNull()
    }
  }
  var scale by remember { mutableFloatStateOf(1f) }
  var ox by remember { mutableFloatStateOf(0f) }
  var oy by remember { mutableFloatStateOf(0f) }
  Box(
    Modifier.fillMaxSize().pointerInput(Unit) {
      detectTransformGestures { _, pan, zoom, _ ->
        scale = (scale * zoom).coerceIn(1f, 8f)
        if (scale > 1f) { ox += pan.x; oy += pan.y } else { ox = 0f; oy = 0f }
        onZoom(scale > 1.01f)
      }
    },
    contentAlignment = Alignment.Center,
  ) {
    bmp?.let {
      Image(
        it.asImageBitmap(), null,
        Modifier.fillMaxSize().graphicsLayer(scaleX = scale, scaleY = scale, translationX = ox, translationY = oy),
        contentScale = ContentScale.Fit,
      )
    } ?: CyclingLoader(Modifier.size(96.dp))
  }
}
