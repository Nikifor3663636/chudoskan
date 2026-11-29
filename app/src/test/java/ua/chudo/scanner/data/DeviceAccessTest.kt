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

    @Test fun otherStatusesAreHandledByTheCaller() {
        assertNull(deviceAccessOf("enroll", required = false))
        assertNull(deviceAccessOf("prove", required = true))
    }
}
