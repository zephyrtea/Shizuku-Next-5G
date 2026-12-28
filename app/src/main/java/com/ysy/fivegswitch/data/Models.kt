package com.ysy.fivegswitch.data

enum class AuthState { GRANTED, NOT_INSTALLED, NOT_RUNNING, WAITING, DENIED, UNAUTHORIZED, TIMEOUT }

enum class MasterState { ALL_ON, ALL_OFF, PARTIAL, SINGLE_ON, SINGLE_OFF, NO_AVAILABLE, UNKNOWN }

enum class ChipState { ON, OFF, UNSUPPORTED, NO_SIM, NO_SERVICE, READ_ONLY, UNKNOWN }

enum class LogLevel { CMD, OK, WARN, ERROR, CLOSE }

data class LogEntry(
    val time: String,
    val content: String,
    val level: LogLevel
)

data class HistoryEntry(
    val time: String,
    val target: String,
    val action: String,
    val result: String
)

/** 切换历史结果分类（徽章配色依据，不再依赖对中文结果串做 contains 匹配） */
enum class HistoryResult { OK, ABORTED, ABORTED_INCOMPLETE, FAILED, DISCONNECTED, BUSY }

data class SlotUi(
    val slot: Int,
    val subId: Int = -1,
    val carrier: String = "",
    val mask: Long = -1L,
    val state: Int = -1,
    /** 该槽位存在有效 SIM/subId（用于区分「无卡」与「有卡但不支持 5G」） */
    val present: Boolean = false,
    /** 有卡且判定支持 5G，可参与切换与总开关聚合 */
    val available: Boolean = false,
    val chip: ChipState = ChipState.NO_SIM
)

data class WritingProgress(
    val current: Int,
    val total: Int,
    val slotName: String,
    val subId: Int,
    val percent: Int
)

data class DesyncInfo(
    val slotName: String,
    val uiText: String,
    val readMask: String
)

data class UiState(
    val loaded: Boolean = false,
    val loadError: String? = null,
    val phonePermGranted: Boolean = false,
    val phonePermRequestSeq: Int = 0,
    val offline: Boolean = false,
    val globalLog: Boolean = false,
    val hideBackground: Boolean = true,
    val authState: AuthState = AuthState.WAITING,
    val shizukuInstalled: Boolean = false,
    val shizukuRunning: Boolean = false,
    val shizukuVersion: Int = 0,
    val writeDirect: Boolean = false,
    val grantLastAt: Long = 0L,
    val grantLastOk: Boolean = false,
    val grantMsg: String = "",
    val grantCooldownRemainMs: Long = 0L,
    val batteryExempt: Boolean = false,
    val userServiceDetail: String = "未连接",
    val userServiceConnected: Boolean = false,
    val aircraftMode: Boolean = false,
    val noSim: Boolean = false,
    val bothUnsupported: Boolean = false,
    val slot0: SlotUi = SlotUi(0),
    val slot1: SlotUi = SlotUi(1),
    val master: MasterState = MasterState.NO_AVAILABLE,
    val writing: WritingProgress? = null,
    val desync: DesyncInfo? = null,
    val snapshotText: String = "",
    val forceAllLayers: Boolean = false,
    val alignMask: Boolean = true,
    val tileLabel: String = "",
    /** 磁贴点击方式：0 按配置 / 1 总开关 / 2 仅卡 1 / 3 仅卡 2 */
    val tileMode: Int = 0,
    val themeMode: Int = 0,
    val tab: Int = 0,
    val logs: List<LogEntry> = emptyList(),
    val logFilter: Int = 0,
    val logSearch: String = "",
    val history: List<HistoryEntry> = emptyList(),
    val refreshing: Boolean = false,
    val toast: String? = null,
    val toastSeq: Int = 0,
    val toastTone: Int = 0,
    /** 仅 Debug：模拟写入失败的开关与错误码（持久化，界面直接读这两项） */
    val injectFail: Boolean = false,
    val injectCode: Int = 255
)
