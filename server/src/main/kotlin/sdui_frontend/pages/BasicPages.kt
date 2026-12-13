package sdui_frontend.pages

import sdui_frontend.ui.dsl.Column
import sdui_frontend.ui.dsl.LazyColumn
import sdui_frontend.ui.dsl.LazyRow
import sdui_frontend.ui.dsl.Row
import sdui_frontend.ui.dsl.carry
import sdui_frontend.ui.dsl.navigate
import sdui_frontend.ui.dsl.Modifier
import sdui_frontend.ui.dsl.Text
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

internal val pageB: CachedPage by lazy {
    cached {
        Column(Modifier.padding(30)) {
            Text(" --- BBB ---")
            Box {
                Text("Helooolo!", Modifier.padding(40).color(0xFFAA66BB))
                Text("Hellppo!")
            }
            Button("navigate") { navigate("c") }
            Divider()
            Button("click!!") { click("333") }
            Divider(Modifier.padding(20, 80))
            Button("click for scrolll!!") { navigate("d") }
        }
    }
}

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
