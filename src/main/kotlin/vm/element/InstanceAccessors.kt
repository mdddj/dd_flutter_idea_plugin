package vm.element

/**
 * 完整 `Instance` 与 `@Instance` 引用在协议里是两套类型：
 * `Instance extends Object`，`@Instance extends @Object`。
 * 但两者都暴露同样的这几个字段，取值工具只需要这些。
 */
interface InstanceAccessors {

    /**
     * 对象的唯一标识符。
     */
    fun getId(): String

    /**
     * String 的 codeunit 总数。
     */
    fun getLength(): Int

    /**
     * 该实例的字符串形式的值。
     *
     * 可以返回 <code>null</code>。
     */
    fun getValueAsString(): String?

    /**
     * String 的 [getValueAsString] 是否被截断。
     */
    fun getValueAsStringIsTruncated(): Boolean
}
