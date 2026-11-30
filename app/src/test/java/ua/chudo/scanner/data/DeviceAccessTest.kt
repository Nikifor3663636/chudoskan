package ua.chudo.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** М'який режим прив'язки: телефон чекає підтвердження, але співробітник не заблокований. */
class DeviceAccessTest {
    @Test fun notRequiredLetsStaffIn() {
        assertEquals(DeviceAccess.Unconfirmed, deviceAccessOf("pending", required = false))
        assertEquals(DeviceAccess.Unconfirmed, deviceAccessOf("another_pending", required = false))
    }

    @Test fun requiredWaitsForApproval() {
        assertEquals(DeviceAccess.Pending, deviceAccessOf("pending", required = true))
    }

    @Test fun oldGatewayWithoutFlagIsStrict() {
        assertEquals(DeviceAccess.Pending, deviceAccessOf("pending", required = null))
    }

    @Test fun blockedPhoneIsAlwaysBlocked() {
        assertEquals(DeviceAccess.Blocked, deviceAccessOf("blocked", required = false))
        assertEquals(DeviceAccess.Blocked, deviceAccessOf("blocked", required = true))
    }

    @Test fun oneAccountPerPhone() {
        assertEquals(DeviceAccess.Taken, deviceAccessOf("blocked", required = true, reason = "device_taken"))
        assertEquals(DeviceAccess.UpdateApp, deviceAccessOf("blocked", required = true, reason = "update_app"))
        assertEquals(DeviceAccess.Blocked, deviceAccessOf("blocked", required = true, reason = "something_new"))
    }

    @Test fun deviceIdIsStableHashWithoutRawAndroidId() {
        val id = deviceIdOf("a1b2c3d4e5f60718")
        assertEquals(64, id?.length)
        assertEquals(id, deviceIdOf(" a1b2c3d4e5f60718 "))
        assertEquals(false, id!!.contains("a1b2c3d4e5f60718"))
        assertNull(deviceIdOf(null))
        assertNull(deviceIdOf(""))
        assertNull(deviceIdOf("9774d56d682e549c"))
    }

    /** Render Free спить чи немає мережі: у м'якому режимі співробітник працює, обов'язкову прив'язку не послаблюємо. */
    @Test fun gatewayDownInSoftModeLetsStaffIn() {
        assertEquals(DeviceAccess.Unconfirmed, accessWhenGatewayDown(lastRequired = false))
    }

    @Test fun gatewayDownBeforeFirstAnswerLetsStaffIn() {
        // Дані все одно захищає сервер: без сесії підтвердженого телефону Supabase їх не віддасть.
        assertEquals(DeviceAccess.Unconfirmed, accessWhenGatewayDown(lastRequired = null))
    }

    @Test fun gatewayDownWhenRequiredStaysAnError() {
        assertNull(accessWhenGatewayDown(lastRequired = true))
    }

    @Test fun otherStatusesAreHandledByTheCaller() {
        assertNull(deviceAccessOf("enroll", required = false))
        assertNull(deviceAccessOf("prove", required = true))
    }
}
