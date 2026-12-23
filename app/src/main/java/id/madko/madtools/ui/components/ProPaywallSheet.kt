package id.madko.madtools.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.madko.madtools.R
import id.madko.madtools.data.PurchaseLaunchResult
import id.madko.madtools.model.ProPlanId
import id.madko.madtools.model.ProPlanOffer
import id.madko.madtools.model.ProState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProPaywallSheet(
    proState: ProState,
    offers: List<ProPlanOffer>,
    onSubscribe: (Activity, ProPlanId) -> PurchaseLaunchResult,
    onRestore: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    var selectedPlan by remember { mutableStateOf(ProPlanId.YEARLY) }

    val orderedOffers = remember(offers) {
        val byId = offers.associateBy { it.planId }
        listOf(ProPlanId.YEARLY, ProPlanId.MONTHLY, ProPlanId.WEEKLY).map { id ->
            byId[id] ?: ProPlanOffer(id, id.fallbackPriceIdr)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Box(
                        modifier = Modifier.size(44.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WorkspacePremium,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.pro_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.pro_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (proState.freeTrialsRemaining > 0) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                ) {
                    Text(
                        text = stringResource(
                            R.string.pro_trial_remaining,
                            proState.freeTrialsRemaining,
                            proState.freeTrialsMax
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    R.string.pro_perk_word,
                    R.string.pro_perk_edit_sign,
                    R.string.pro_perk_security_images,
                    R.string.pro_perk_offline
                ).forEach { perkRes ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(perkRes),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                orderedOffers.forEach { offer ->
                    val isSelected = selectedPlan == offer.planId
                    val titleRes = when (offer.planId) {
                        ProPlanId.YEARLY -> R.string.pro_plan_yearly
                        ProPlanId.MONTHLY -> R.string.pro_plan_monthly
                        ProPlanId.WEEKLY -> R.string.pro_plan_weekly
                    }
                    val periodRes = when (offer.planId) {
                        ProPlanId.YEARLY -> R.string.pro_period_yearly
                        ProPlanId.MONTHLY -> R.string.pro_period_monthly
                        ProPlanId.WEEKLY -> R.string.pro_period_weekly
                    }
                    val badgeRes = when (offer.planId) {
                        ProPlanId.YEARLY -> R.string.pro_badge_best_value
                        ProPlanId.MONTHLY -> null
                        ProPlanId.WEEKLY -> null
                    }

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.background,
                        border = BorderStroke(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { selectedPlan = offer.planId }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { selectedPlan = offer.planId }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = stringResource(titleRes),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (offer.hasFreeTrial) {
                                        val trialLabel = formatTrialPeriodLabel(context, offer.freeTrialPeriodIso)
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.tertiaryContainer
                                        ) {
                                            Text(
                                                text = stringResource(R.string.pro_badge_free_trial, trialLabel),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    } else if (badgeRes != null) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.primary
                                        ) {
                                            Text(
                                                text = stringResource(badgeRes),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = offer.formattedPrice,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = stringResource(periodRes),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            val selectedOffer = orderedOffers.firstOrNull { it.planId == selectedPlan }
            Button(
                onClick = {
                    val activity = context.findActivity()
                    if (activity == null) {
                        Toast.makeText(context, R.string.pro_billing_unavailable, Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    when (val res = onSubscribe(activity, selectedPlan)) {
                        PurchaseLaunchResult.Launched -> onDismiss()
                        PurchaseLaunchResult.ProductNotConfigured -> Toast.makeText(
                            context,
                            R.string.pro_product_not_published,
                            Toast.LENGTH_LONG
                        ).show()
                        is PurchaseLaunchResult.Error -> Toast.makeText(
                            context,
                            res.message,
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                shape = CircleShape,
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text(
                    text = stringResource(
                        if (selectedOffer?.hasFreeTrial == true) R.string.pro_cta_start_trial
                        else R.string.pro_cta_subscribe
                    ),
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (selectedOffer?.hasFreeTrial == true) {
                val periodRes = when (selectedOffer.planId) {
                    ProPlanId.YEARLY -> R.string.pro_period_yearly
                    ProPlanId.MONTHLY -> R.string.pro_period_monthly
                    ProPlanId.WEEKLY -> R.string.pro_period_weekly
                }
                val trialLabel = formatTrialPeriodLabel(context, selectedOffer.freeTrialPeriodIso)
                Text(
                    text = stringResource(
                        R.string.pro_trial_disclaimer,
                        trialLabel,
                        selectedOffer.formattedPrice,
                        stringResource(periodRes)
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                TextButton(onClick = onRestore) {
                    Text(stringResource(R.string.pro_restore_purchases))
                }
            }
        }
    }
}

private fun formatTrialPeriodLabel(context: Context, isoPeriod: String?): String {
    if (isoPeriod.isNullOrBlank()) return ""
    val match = Regex("^P(\\d+)([DWMY])$", RegexOption.IGNORE_CASE).matchEntire(isoPeriod.trim())
        ?: return isoPeriod
    val count = match.groupValues[1].toIntOrNull() ?: return isoPeriod
    val unitRes = when (match.groupValues[2].uppercase()) {
        "D" -> R.string.pro_unit_day
        "W" -> R.string.pro_unit_week
        "M" -> R.string.pro_unit_month
        "Y" -> R.string.pro_unit_year
        else -> return isoPeriod
    }
    return "$count ${context.getString(unitRes)}"
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
