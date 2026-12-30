plugins { id("com.android.asset-pack") }

// The second voice. Google Play delivers it only to people who ask for it.
assetPack {
    packName = "voice_gentle"
    dynamicDelivery { deliveryType = "on-demand" }
}
