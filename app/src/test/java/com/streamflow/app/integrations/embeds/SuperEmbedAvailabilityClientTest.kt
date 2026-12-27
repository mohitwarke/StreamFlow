package com.streamflow.app.integrations.embeds

import org.junit.Assert.assertEquals
import org.junit.Test

class SuperEmbedAvailabilityClientTest {

    @Test
    fun parsesAvailabilityResponsesAccurately() {
        val client = SuperEmbedAvailabilityClient()
        assertEquals(ProviderAvailabilityStatus.AVAILABLE, client.parseAvailabilityBody("1"))
        assertEquals(ProviderAvailabilityStatus.AVAILABLE, client.parseAvailabilityBody(" 1\n"))
        assertEquals(ProviderAvailabilityStatus.UNAVAILABLE, client.parseAvailabilityBody("0"))
        assertEquals(ProviderAvailabilityStatus.UNKNOWN, client.parseAvailabilityBody(""))
        assertEquals(ProviderAvailabilityStatus.UNKNOWN, client.parseAvailabilityBody("error"))
        assertEquals(ProviderAvailabilityStatus.UNKNOWN, client.parseAvailabilityBody(null))
    }
}
