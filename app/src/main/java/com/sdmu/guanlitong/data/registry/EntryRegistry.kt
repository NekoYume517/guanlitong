package com.sdmu.guanlitong.data.registry

import com.sdmu.guanlitong.data.SchoolService
import com.sdmu.guanlitong.data.ServiceFeature

/**
 * 统一入口注册表：服务、功能入口一次性声明，功能页、账号页、概览与路由只从这里读。
 *
 * 内置项由 [BuiltinEntries] 在首次访问时登记；插件/扩展只需调用 [registerService]
 * 或 [registerFeature] 一次，无需再改任何 `when` 分支或硬编码清单。
 */
object EntryRegistry {
    private val services = LinkedHashMap<String, SchoolService>()
    private val features = LinkedHashMap<String, ServiceFeature>()

    init {
        BuiltinEntries.services.forEach { registerService(it) }
        BuiltinEntries.features.forEach { registerFeature(it) }
    }

    @Synchronized
    fun registerService(service: SchoolService): SchoolService {
        services[service.id] = service
        return service
    }

    @Synchronized
    fun registerFeature(feature: ServiceFeature): ServiceFeature {
        features[feature.id] = feature
        return feature
    }

    @Synchronized
    fun registerAll(
        newServices: List<SchoolService> = emptyList(),
        newFeatures: List<ServiceFeature> = emptyList(),
    ) {
        newServices.forEach { services[it.id] = it }
        newFeatures.forEach { features[it.id] = it }
    }

    @Synchronized
    fun services(): List<SchoolService> = services.values.toList()

    @Synchronized
    fun features(): List<ServiceFeature> = features.values.toList()

    @Synchronized
    fun serviceById(id: String): SchoolService? = services[id]

    @Synchronized
    fun featureById(id: String): ServiceFeature? = features[id]
}
