package com.opencut.editor.model

/** One-tap styles: each template restyles every clip in the project. */
data class Template(val id: String, val name: String, val icon: String, val description: String)

object Templates {
    val all = listOf(
        Template("cinematic", "Cinematic", "🎬", "Film look, cinema bars, slow zoom, fades"),
        Template("vlog", "Vlog", "📹", "Bright colours, push transitions, title"),
        Template("retro", "Retro VHS", "📼", "VHS noise, vintage colour, flash cuts"),
        Template("montage", "Fast montage", "⚡", "Quick cuts, speed ramps, zoom transitions"),
        Template("travel", "Travel", "✈️", "Golden tones, Ken Burns, soft fades"),
        Template("birthday", "Birthday", "🎂", "Warm colours, spins, party stickers"),
        Template("minimal", "Minimal", "◻️", "Clean cuts, blurred background, quick fades"),
        Template("hook", "Reels hook", "🪝", "9:16, bold hook text, punchy zooms"),
        Template("noir", "Noir", "🖤", "Black & white, grain, slow fades"),
        Template("dreamy", "Dreamy", "☁️", "Soft glow, faded colours, gentle motion"),
    )

    private fun title(text: String, font: String, anim: String, y: Float = 0f, size: Float = 0.08f) =
        TextItem(text = text, font = font, anim = anim, y = y, size = size, bold = true, shadow = true, endMs = 2500)

    fun apply(id: String, p: Project): Project {
        val n = p.clips.size
        fun styled(f: (Int, Clip) -> Clip) = p.clips.mapIndexed { i, c -> f(i, c) }
        fun withTitle(c: Clip, i: Int, t: TextItem) = if (i == 0) c.copy(texts = c.texts + t) else c
        val clips = when (id) {
            "cinematic" -> styled { i, c ->
                withTitle(
                    c.copy(
                        filter = "film", effect = "letterbox", effectAmount = 1f,
                        motion = if (i % 2 == 0) "kbin" else "kbout", motionAmount = 0.08f,
                        transitionIn = if (i == 0) "none" else "fade", transitionMs = 800,
                        fadeInMs = if (i == 0) 800 else 0, fadeOutMs = if (i == n - 1) 1000 else 0,
                    ),
                    i, title("CINEMATIC", "serif", "fade"),
                )
            }
            "vlog" -> styled { i, c ->
                withTitle(
                    c.copy(
                        filter = "vivid", transitionIn = if (i == 0) "none" else if (i % 2 == 0) "slideleft" else "slideright",
                        transitionMs = 400, animIn = if (i == 0) "zoomout" else "none",
                    ),
                    i, title("MY VLOG", "cursive", "typewriter", y = 0.6f),
                )
            }
            "retro" -> styled { i, c ->
                withTitle(
                    c.copy(filter = "vintage", effect = "vhs", effectAmount = 0.7f, transitionIn = if (i == 0) "none" else "flash", transitionMs = 300),
                    i, TextItem(text = "● REC", font = "mono", color = 0xFFFF3B30.toInt(), x = -0.7f, y = 0.85f, size = 0.05f),
                )
            }
            "montage" -> styled { i, c ->
                val base = c.copy(filter = "pop", transitionIn = if (i == 0) "none" else "zoom", transitionMs = 300)
                if (c.type == ClipType.IMAGE) base.copy(trimStartMs = 0, trimEndMs = 1000)
                else base.copy(speedCurve = if (i % 2 == 0) "montage" else "flashin")
            }
            "travel" -> styled { i, c ->
                withTitle(
                    c.copy(
                        filter = "golden", motion = if (i % 2 == 0) "kbin" else "panright", motionAmount = 0.12f,
                        transitionIn = if (i == 0) "none" else "fade", transitionMs = 600,
                    ),
                    i, title("TRAVEL DIARY", "serif", "rise"),
                )
            }
            "birthday" -> styled { i, c ->
                val base = c.copy(filter = "warm", transitionIn = if (i == 0) "none" else "spin", transitionMs = 500)
                if (i == 0) base.copy(
                    texts = base.texts + listOf(
                        title("Happy Birthday!", "cursive", "pop", y = 0.55f, size = 0.09f).copy(color = 0xFFFFE600.toInt(), endMs = -1),
                        TextItem(text = "🎉", size = 0.12f, bold = false, x = -0.6f, y = -0.6f),
                        TextItem(text = "🎂", size = 0.12f, bold = false, x = 0.6f, y = -0.6f),
                    )
                ) else base
            }
            "minimal" -> styled { i, c -> c.copy(filter = "none", effect = "none", transitionIn = if (i == 0) "none" else "fade", transitionMs = 300, fill = false) }
            "hook" -> styled { i, c ->
                val base = c.copy(filter = "vivid", animIn = "zoomout", animMs = 400, transitionIn = if (i == 0) "none" else "slideup", transitionMs = 350)
                if (i == 0) base.copy(
                    texts = base.texts + TextItem(
                        text = "Wait for it… 👀", size = 0.07f, y = 0.55f, outline = true, anim = "pop", font = "black", endMs = 2500,
                    )
                ) else base
            }
            "noir" -> styled { i, c ->
                c.copy(filter = "noir", effect = "grain", effectAmount = 0.5f, transitionIn = if (i == 0) "none" else "fade", transitionMs = 900)
            }
            "dreamy" -> styled { i, c ->
                c.copy(
                    filter = "fade", effect = "glow", effectAmount = 0.5f, motion = "kbin", motionAmount = 0.06f,
                    transitionIn = if (i == 0) "none" else "fade", transitionMs = 700,
                )
            }
            else -> p.clips
        }
        val aspect = if (id == "hook") Aspect.R9_16 else p.aspect
        val background = if (id == "minimal") "blur" else p.background
        return p.copy(clips = clips, aspect = aspect, background = background)
    }
}
