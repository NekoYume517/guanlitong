package com.sdmu.guanlitong.data.registry

import com.sdmu.guanlitong.data.SchoolService
import com.sdmu.guanlitong.data.ServiceFeature
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 统一入口注册表：服务、功能入口一次性声明，功能页、账号页、概览与路由只从这里读。
 *
 * 内置项由 [BuiltinEntries] 在首次访问时登记；插件/扩展只需调用 [registerService]
 * 或 [registerFeature] 一次，无需再改任何 `when` 分支或硬编码清单。
 */
object EntryRegistry {
    private val services = LinkedHashMap<String, SchoolService>()
    private val features = LinkedHashMap<String, ServiceFeature>()

    private val _revision = MutableStateFlow(0)

    /** 入口变更版本；页面收集它来在插件安装/卸载后重组。 */
    val revision: StateFlow<Int> = _revision.asStateFlow()

    init {
        BuiltinEntries.services.forEach { registerService(it) }
        BuiltinEntries.features.forEach { registerFeature(it) }
    }

    @Synchronized
    fun registerService(service: SchoolService): SchoolService {
        services[service.id] = service
        _revision.value++
        return service
    }

    @Synchronized
    fun registerFeature(feature: ServiceFeature): ServiceFeature {
        features[feature.id] = feature
        _revision.value++
        return feature
    }

    @Synchronized
    fun unregisterService(id: String) {
        if (services.remove(id) != null) _revision.value++
    }

    @Synchronized
    fun unregisterFeature(id: String) {
        if (features.remove(id) != null) _revision.value++
    }

    @Synchronized
    fun registerAll(
        newServices: List<SchoolService> = emptyList(),
        newFeatures: List<ServiceFeature> = emptyList(),
    ) {
        newServices.forEach { services[it.id] = it }
        newFeatures.forEach { features[it.id] = it }
        if (newServices.isNotEmpty() || newFeatures.isNotEmpty()) _revision.value++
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
