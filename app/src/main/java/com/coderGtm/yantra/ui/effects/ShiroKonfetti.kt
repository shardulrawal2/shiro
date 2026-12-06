package com.coderGtm.yantra.ui.effects

import nl.dionsegijn.konfetti.core.PartyFactory
import nl.dionsegijn.konfetti.core.Position
import nl.dionsegijn.konfetti.core.emitter.Emitter
import nl.dionsegijn.konfetti.core.models.Size
import nl.dionsegijn.konfetti.xml.KonfettiView
import java.util.concurrent.TimeUnit

/**
 * Shared celebratory Konfetti bursts for Shiro leveling up, Arcade victories,
 * Overclock completion, Party drops, and the Konami Golden Shiro unlock.
 */
object ShiroKonfetti {
    fun burstCelebration(
        view: KonfettiView,
        colors: List<Int> = listOf(0xFF4FC3F7.toInt(), 0xFFFFD54F.toInt(), 0xFF00E676.toInt(), 0xFFFF5C8D.toInt()),
    ) {
        val party = PartyFactory(Emitter(duration = 120, TimeUnit.MILLISECONDS).max(95))
            .spread(360)
            .sizes(Size.SMALL, Size.MEDIUM)
            .colors(colors)
            .position(Position.Relative(0.5, 0.35))
            .build()
        view.start(party)
    }

    fun burstGolden(view: KonfettiView) {
        burstCelebration(
            view = view,
            colors = listOf(0xFFFFD700.toInt(), 0xFFFFF8E1.toInt(), 0xFF00F5D4.toInt(), 0xFFFFB300.toInt()),
        )
    }

    fun rainParty(view: KonfettiView) {
        val party = PartyFactory(Emitter(duration = 2500, TimeUnit.MILLISECONDS).perSecond(55))
            .angle(270)
            .spread(80)
            .sizes(Size.SMALL, Size.MEDIUM)
            .colors(listOf(0xFFFF0080.toInt(), 0xFF00F5D4.toInt(), 0xFFFFD700.toInt(), 0xFF7C4DFF.toInt()))
            .position(Position.Relative(0.0, 0.0).between(Position.Relative(1.0, 0.0)))
            .build()
        view.start(party)
    }
}
