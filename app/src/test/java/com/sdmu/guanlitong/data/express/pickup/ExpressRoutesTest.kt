package com.sdmu.guanlitong.data.express.pickup

import com.sdmu.guanlitong.data.FeatureAction
import com.sdmu.guanlitong.ui.navigation.Dest
import com.sdmu.guanlitong.ui.navigation.Routes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 快递助手受控路由：功能入口路径可以被 decode / actionOf 原样还原。 */
class ExpressRoutesTest {

    @Test
    fun expressFeatureRoutesRoundTrip() {
        val routes = listOf(
            "express_pickup",
            "express_pickup/Lookup",
            "express_pickup/Lookup/pickup",
            "express_pickup/Identity",
        )
        routes.forEach { route ->
            val dest = Routes.decode(route)
            assertEquals(route, dest?.route)
            assertEquals(FeatureAction.Route(route), Routes.actionOf(route))
            assertEquals(route, Routes.routeOf(FeatureAction.Route(route)))
        }
    }

    @Test
    fun expressRouteDecodesControlledTabsOnly() {
        assertEquals(Dest.ExpressPickup("Lookup", "pickup"), Routes.decode("express_pickup/Lookup/pickup"))
        assertNull(Routes.decode("express_pickup/Unknown"))
        assertNull(Routes.decode("express_pickup/Lookup/other"))
        assertNull(Routes.decode("express_pickup/Lookup/pickup/extra"))
    }
}
