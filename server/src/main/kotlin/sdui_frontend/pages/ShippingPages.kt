package sdui_frontend.pages

import sdui_frontend.backend.BackendApi
import sdui_frontend.domain.toEuro
import sdui_frontend.i18n.Messages
import sdui_frontend.mvvm.PageContext
import sdui_frontend.mvvm.PageInput
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.component.Validation
import sdui_frontend.ui.dsl.Column
import sdui_frontend.ui.dsl.Modifier
import sdui_frontend.ui.dsl.Row
import sdui_frontend.ui.dsl.Text
import sdui_frontend.ui.dsl.carry
import sdui_frontend.ui.dsl.navigate
import sdui_frontend.viewmodel.ShippingUiState
import sdui_frontend.viewmodel.ShippingViewModel

fun shippingView(messages: Messages, state: ShippingUiState): AppComponent =
    pageRoot(title = messages["ship.title"]) {
        pageHeader(
            title = messages["ship.title"],
            subtitle = messages["ship.subtitle"],
            route = "warehouse",
        )

        state.created?.let { shipment ->
            noticeBanner(messages.format("ship.created", shipment.id), C_SUCCESS, "✓")
            card {
                Text(messages.format("ship.tracking", shipment.tracking), Modifier.color(C_INK).fontSize(14))
                Text(messages.format("ship.price", shipment.priceCents.toEuro()), Modifier.color(C_INK).fontSize(14))
                QrCode(shipment.tracking, Modifier.fillMaxWidth().height(180))
            }
        }
        state.error?.let { error ->
            noticeBanner(messages.format("ship.error", error), C_ERROR, "⚠")
        }

        sectionTitle(messages["ship.new"], accent = C_BROWN)
        card {
            Dropdown(
                key = "ship-customer",
                options = state.customers.map { it.id },
                selected = state.customers.firstOrNull()?.id,
                label = messages["ship.customer"],
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                state.customers.joinToString(" · ") { "${it.id} ${it.name}" },
                Modifier.color(C_MUTED).fontSize(12),
            )
            TextField(
                "ship-items",
                value = "",
                modifier = Modifier.fillMaxWidth(),
                label = messages["ship.items"],
                validation = Validation(required = true, message = messages["ship.itemsHint"]),
            )
            Dropdown(
                key = "ship-box",
                options = state.boxes.map { it.code },
                selected = state.boxes.firstOrNull()?.code,
                label = messages["ship.box"],
                modifier = Modifier.fillMaxWidth(),
            )
            Dropdown(
                key = "ship-provider",
                options = state.providers.map { it.id },
                selected = state.providers.firstOrNull()?.id,
                label = messages["ship.provider"],
                modifier = Modifier.fillMaxWidth(),
            )
            primaryButton(messages["ship.create"]) {
                carry("ship-customer", "ship-items", "ship-box", "ship-provider")
                navigate("warehouse/ship", "ship" to "1")
            }
        }

        sectionTitle(messages["ship.boxes"], accent = C_BROWN)
        state.boxes.forEach { box ->
            card {
                Row(Modifier.fillMaxWidth().spacing(12)) {
                    iconTile("📦", C_BROWN)
                    Column(Modifier.weight(1f).spacing(2)) {
                        Text("${box.code} · ${box.label}", Modifier.color(C_INK).fontSize(15).bold())
                        Text(
                            messages.format("ship.boxInfo", box.maxWeightKg, box.priceCents.toEuro()),
                            Modifier.color(C_MUTED).fontSize(13),
                        )
                    }
                }
            }
        }

        sectionTitle(messages["ship.providers"], accent = C_BROWN)
        state.providers.forEach { provider ->
            card {
                Row(Modifier.fillMaxWidth().spacing(12)) {
                    iconTile("🚚", C_TEAL)
                    Column(Modifier.weight(1f).spacing(2)) {
                        Text("${provider.id} · ${provider.name}", Modifier.color(C_INK).fontSize(15).bold())
                        Text(
                            messages["ship.type." + provider.type.name.lowercase()] + " · " +
                                provider.priceCents.toEuro() + " · " + "★".repeat(provider.rating),
                            Modifier.color(C_MUTED).fontSize(13),
                        )
                    }
                }
            }
        }

        sectionTitle(messages["ship.history"], accent = C_BROWN)
        if (state.shipments.isEmpty()) {
            emptyState(messages["ship.none"], "📦", C_BROWN)
        }
        state.shipments.forEach { shipment ->
            card {
                Row(Modifier.fillMaxWidth().spacing(12)) {
                    iconTile("🚚", C_TEAL)
                    Column(Modifier.weight(1f).spacing(2)) {
                        Text("${shipment.id} · ${shipment.customerName}", Modifier.color(C_INK).fontSize(15).bold())
                        Text(
                            "${shipment.tracking} · ${shipment.boxCode} · ${shipment.priceCents.toEuro()}",
                            Modifier.color(C_MUTED).fontSize(13),
                        )
                        Text(shipment.items.joinToString(", "), Modifier.color(C_MUTED).fontSize(12))
                    }
                }
            }
        }
    }

suspend fun shippingPage(messages: Messages, api: BackendApi, vararg input: Pair<String, Any?>): AppComponent =
    shippingView(messages, ShippingViewModel(api).uiState(PageInput.of(*input), PageContext(messages)))
