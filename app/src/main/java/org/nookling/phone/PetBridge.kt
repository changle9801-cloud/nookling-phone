package org.nookling.phone

import android.webkit.JavascriptInterface

/**
 * window.nooklingAndroid in the floating window's page (assets/web/pet.js).
 */
class PetBridge(private val pet: PetService) {

    @JavascriptInterface
    fun ready() = pet.post { pet.onPetPageReady() }

    @JavascriptInterface
    fun onPeekTapped() = pet.post { pet.onPeekTapped() }

    @JavascriptInterface
    fun onBodyTapped() = pet.post { pet.onBodyTapped() }

    @JavascriptInterface
    fun onTouchEvent(kind: String) = pet.post { pet.onPhysicalEvent(kind) }

    @JavascriptInterface
    fun eyeLook() = pet.post { pet.triggerEyeLook() }

    @JavascriptInterface
    fun openChat() = pet.post { pet.openChatOverlay() }

    @JavascriptInterface
    fun openQuickReply() = pet.post { pet.openQuickReply() }

    @JavascriptInterface
    fun openHome() = pet.post { pet.openHome() }

    @JavascriptInterface
    fun retreat() = pet.post { pet.onUserRetreat() }

    @JavascriptInterface
    fun onRetreated() = pet.post { pet.onRetreatFinished() }

    @JavascriptInterface
    fun onRunInFinished() = pet.post { pet.onRunInFinished() }

    @JavascriptInterface
    fun menu() = pet.post { pet.showMenu() }

    /** She would like a little walk along the bottom of the screen (the service says no when it does not fit). */
    @JavascriptInterface
    fun wantStroll() = pet.post { pet.onStrollWish() }

    /** She jumped out from below the bottom edge by herself (not tapped). */
    @JavascriptInterface
    fun climbOut() = pet.post { pet.onClimbedOut() }

    /** Synced tactile haptic cue from animation timestamps (e.g. exact knuckle hits in knock_screen). */
    @JavascriptInterface
    fun haptic(kind: String) = pet.post { pet.onHaptic(kind) }

    /** Synced cozy procedural sound-effect cue (footsteps scaled by distance, glass knocks, skate shimmer). */
    @JavascriptInterface
    fun sfx(kind: String) = pet.post { pet.onSfx(kind) }

    /** Live projected hand-bone normalized coordinates (0..1) inside the pet window for across-the-glass palm targets. */
    @JavascriptInterface
    fun onHandAnchor(nx: Float, ny: Float) = pet.post { pet.onHandAnchorUpdated(nx, ny) }

    /** Live projected 3D fishing rod tip normalized coordinates inside the pet window for FishingOverlay silk line. */
    @JavascriptInterface
    fun onFishingRodTip(nx: Float, ny: Float) = pet.post { pet.onFishingRodTipUpdated(nx, ny) }
}
