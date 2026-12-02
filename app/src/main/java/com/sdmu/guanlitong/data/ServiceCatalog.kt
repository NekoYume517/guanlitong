package com.sdmu.guanlitong.data

import com.sdmu.guanlitong.data.registry.EntryRegistry

/**
 * 校园服务目录的只读门面。数据来自 [EntryRegistry]，不再在这里维护硬编码清单。
 *
 * 「功能」页与「账号管理」用 [SchoolService.showInFeatures] / [SchoolService.showInAccounts]
 * 决定是否展示；新增服务只需在注册表 register 一次。
 */
object ServiceCatalog {

    val services: List<SchoolService>
        get() = EntryRegistry.services()

    /** 「功能」页顶部的服务分类。 */
    val featureServices: List<SchoolService>
        get() = services.filter { it.showInFeatures }

    /** 「我的」与概览「账号状态」展示需要独立登录的服务。 */
    val accountServices: List<SchoolService>
        get() = services.filter { it.showInAccounts }

    fun byId(id: String): SchoolService? = EntryRegistry.serviceById(id)
}
