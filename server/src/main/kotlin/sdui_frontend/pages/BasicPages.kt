package sdui_frontend.pages

import sdui_frontend.i18n.Messages
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.dsl.Column
import sdui_frontend.ui.dsl.LazyColumn
import sdui_frontend.ui.dsl.LazyRow
import sdui_frontend.ui.dsl.Row
import sdui_frontend.ui.dsl.SduiModifier
import sdui_frontend.ui.dsl.carry
import sdui_frontend.ui.dsl.navigate
import sdui_frontend.ui.dsl.pageMeta
import sdui_frontend.ui.dsl.Modifier
import sdui_frontend.ui.dsl.Text
import sdui_frontend.ui.dsl.UiScope
import sdui_frontend.ui.style.FILL

internal val pageA: CachedPage by lazy {
    cached {
        Column {
            TextField("abTuT", "some zzTexttt", Modifier.padding(top = 50))
            Box(Modifier.padding(200).color(0xFF553345)) {
                Text("AAjjjjjAAAAA")
                Text("AAAAAkkkkkkkkkkkAA")
            }
            TextField("abTpuT", "someio Texttt")
            Text("AAAAAAA")
            Box(Modifier.padding(40).color(0xFFAA66BB)) {
                Text("Helooolo!")
                Text("Hellppo!")
            }
            Button("click!!") { click("333") }
            Button("This should carry over data.") {
                carry("abTpuT")
                navigate("e")
            }
        }
    }
}

internal val pageB: LocalizedPage = LocalizedPage { messages -> basicsPage(messages) }

/** Small colored block for the layout demos. */
private fun UiScope.demoBlock(label: String, color: Long, modifier: SduiModifier) {
    Box(modifier.color(color).corner(12).padding(vertical = 16).center()) {
        Text(label, Modifier.color(C_WHITE).fontSize(14).bold())
    }
}

/**
 * Layout basics: what Column, Row, Box, Grid and the scrolling primitives do,
 * each with a live example instead of abstract prose.
 */
fun basicsPage(messages: Messages): AppComponent = LazyColumn(
    Modifier.fillMaxWidth().padding(16).spacing(14),
) {
    hero(messages["basics.title"], messages["basics.subtitle"], color = C_BROWN)

    sectionTitle(messages["basics.column"])
    card {
        Text(messages["basics.columnHint"], Modifier.color(C_MUTED).fontSize(13))
        Column(Modifier.fillMaxWidth().spacing(8)) {
            repeat(3) { index ->
                demoBlock(
                    messages.format("basics.item", index + 1),
                    if (index % 2 == 0) C_PRIMARY else C_TEAL,
                    Modifier.fillMaxWidth(),
                )
            }
        }
    }

    sectionTitle(messages["basics.row"])
    card {
        Text(messages["basics.rowHint"], Modifier.color(C_MUTED).fontSize(13))
        Row(Modifier.fillMaxWidth().spacing(8)) {
            demoBlock("1", C_PRIMARY, Modifier.weight(1f))
            demoBlock("2", C_TEAL, Modifier.weight(2f))
            demoBlock("1", C_ROSE, Modifier.weight(1f))
        }
    }

    sectionTitle(messages["basics.box"])
    card {
        Text(messages["basics.boxHint"], Modifier.color(C_MUTED).fontSize(13))
        Box(Modifier.fillMaxWidth().height(140).color(C_GHOST).corner(16).center()) {
            Box(Modifier.width(96).height(96).color(C_AMBER).corner(48)) {}
            Text(messages["basics.boxOverlay"], Modifier.color(C_INK).fontSize(13).bold())
        }
    }

    sectionTitle(messages["basics.grid"])
    Text(messages["basics.gridHint"], Modifier.color(C_MUTED).fontSize(13))
    Grid(
        phoneColumns = 2,
        tabletColumns = 3,
        expandedColumns = 4,
        modifier = Modifier.fillMaxWidth().spacing(10),
    ) {
        repeat(8) { index ->
            Box(
                Modifier.fillMaxWidth()
                    .color(if (index % 2 == 0) C_CARD else C_LAVENDER)
                    .corner(16)
                    .padding(14),
            ) {
                Text(
                    messages.format("basics.gridTile", index + 1),
                    Modifier.color(C_INK).fontSize(14).bold(),
                )
            }
        }
    }

    sectionTitle(messages["basics.scroll"])
    card {
        Text(messages["basics.scrollHint"], Modifier.color(C_MUTED).fontSize(13))
        LazyRow(Modifier.fillMaxWidth().spacing(8)) {
            items(1..12) { index ->
                Box(
                    Modifier.width(56).height(56)
                        .color(if (index % 2 == 0) C_PRIMARY else C_TEAL)
                        .corner(16)
                        .center(),
                ) {
                    Text("$index", Modifier.color(C_WHITE).fontSize(16).bold())
                }
            }
        }
    }

    sectionTitle(messages["basics.nesting"])
    card {
        Text(messages["basics.nestingHint"], Modifier.color(C_MUTED).fontSize(13))
        Row(Modifier.fillMaxWidth().spacing(10)) {
            Box(Modifier.width(48).height(48).color(C_ROSE).corner(24).center()) {
                Text("Aa", Modifier.color(C_WHITE).fontSize(14).bold())
            }
            Column(Modifier.weight(1f).spacing(4)) {
                Text(messages["basics.nestedTitle"], Modifier.color(C_INK).fontSize(15).bold())
                Text(messages["basics.nestedSubtitle"], Modifier.color(C_MUTED).fontSize(12))
                Row(Modifier.spacing(6)) {
                    Badge("row", Modifier)
                    Badge("badge", Modifier)
                }
            }
        }
    }

    sectionTitle(messages["basics.divider"])
    card {
        Text(messages["basics.dividerHint"], Modifier.color(C_MUTED).fontSize(13))
        Text(messages["basics.aboveDivider"], Modifier.color(C_INK).fontSize(14))
        Divider()
        Spacer(Modifier.height(8))
        Text(messages["basics.belowDivider"], Modifier.color(C_INK).fontSize(14))
    }

    primaryButton(messages["basics.gallery"]) { navigate("gallery") }
    ghostButton(messages["basics.back"]) { navigate("index") }
}.pageMeta(title = messages["basics.title"])

internal val pageC: CachedPage by lazy {
    cached {
        LazyColumn {
            Text("--- CCC ---")
            repeat(3) {
                Box {
                    Text("Helooolo!", Modifier.padding(40).color(0xFFAA66BB))
                    Text("Hellppo!")
                }
                Button("click!!") { click("333") }
            }
            Box {
                Text(
                    "HellpHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppo!",
                    Modifier.fillMaxWidth().height(50),
                )
            }
            LazyRow(Modifier.fillMaxWidth()) {
                items(0..<16) { index ->
                    Text("Hellppo!- $index")
                }
            }
            Button("click!!") { click("333") }
            Button("click for AAa!!") { navigate("a") }
        }
    }
}

internal val pageD: CachedPage by lazy {
    cached {
        Row {
            LazyColumn(Modifier.fillMaxWidth()) {
                items(0..<16) { index ->
                    Image("https://cdn.wallpapersafari.com/46/29/MTLnRp.jpg", Modifier.height(90).width(160))
                    Text("Image $index")
                }

                Divider(Modifier.height(10).width(100).padding(12))

                LazyRow(Modifier.fillMaxWidth().padding(45, 0)) {
                    items(0..<21) { index ->
                        Column {
                            Text("ROW ROW")
                            Text(
                                "ROW lelelel ROW",
                                Modifier.color(if (index % 2 == 0) 0xFF662234 else 0xFF887744),
                            )
                            Text("rowItem $index")
                        }
                    }
                }

                TextField("abTT", "https://cdn.wallpapersafari.com/46/29/MTLnRp.jpg")
                Text("Helltthppo!")
            }

            Text("You can scroll me down :D", Modifier.padding(start = 25).color(0xFF223344))
            Text("lelelel", Modifier.color(0xFFFF0000))
        }
    }
}

internal val pageClick122: CachedPage by lazy {
    cached {
        Column {
            TextField("abTuT", "some Texttt")
            Image("https://cdn.wallpapersafari.com/46/29/MTLnRp.jpg")
            Text("Helltthppo!", Modifier.padding(25, 77))
            Text("Umbertoooo", Modifier.padding(24, 56))
            TextField("abTuT", "some Texttt")
            Button("-- click after entering text") { click("333") }
            Column {
                Text("Helllo")
                Text("afasgrg")
            }
            Button("get data from DB") { click("333") }
        }
    }
}

internal val pageClick112: CachedPage by lazy {
    cached {
        LazyColumn {
            items(0..<10) {
                Image("https://cdn.wallpapersafari.com/46/29/MTLnRp.jpg")
            }
            TextField("abTT", "https://cdn.wallpapersafari.com/46/29/MTLnRp.jpg")
            Text("Helltthppo!")
        }
    }
}

internal val pageImages = LocalizedPage { messages -> imagesPage(messages) }
internal val pageCapabilities = LocalizedPage { messages -> capabilitiesPage(messages) }
internal val pageContract = LocalizedPage { messages -> contractPage(messages) }
internal val pageGallery = LocalizedPage { messages -> galleryPage(messages) }
