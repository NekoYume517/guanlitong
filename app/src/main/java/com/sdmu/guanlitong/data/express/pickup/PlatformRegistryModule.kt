package com.sdmu.guanlitong.data.express.pickup

import com.sdmu.guanlitong.data.express.pickup.model.Platform
import com.sdmu.guanlitong.data.express.pickup.platform.api.PlatformAdapter

/** 平台注册表：各平台适配器按 Platform 索引（原来由 Hilt 收集，现在在 [PickupGraph] 里组装） */
class PlatformRegistry(val adapters: Map<Platform, PlatformAdapter>)
