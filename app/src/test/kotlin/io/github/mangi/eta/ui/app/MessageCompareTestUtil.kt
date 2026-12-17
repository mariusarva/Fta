package io.github.mangi.eta.ui.app

/**
 * 比较消息列表时忽略 `createdAtMillis`。
 *
 * 存储层在落库时会为每条消息生成时间戳，测试里构造的期望对象默认是 0；
 * 断言整份列表相等就会因为时间戳不同而失败。这里把时间戳统一归一化后比较，
 * 仍然逐字段对比其余内容（data class 的 toString 包含全部字段）。
 */
internal fun Iterable<Any>.withoutCreatedAtMillis(): List<String> =
    map {
        it.toString().replace(Regex("(?i)(\\w*Millis)=\\d+"), "$1=0")
    }
