package codegen
// 自动生成的插件信息类,不要修改这个文件,否则会导致插件功能失效
object FlutterXPluginInfo {
    const val VERSION: String = "7.3.4"
    const val NAME: String = "FlutterX"
    const val CHANGELOG: String = """
<h2>7.3.4 - 2026-10-29</h2>

<h3>New Features</h3>

<ul><li>Added a status bar entry that launches Xcode iOS simulators. It lists the available simulators, boots the one you pick, and brings the simulator UI to the front. The entry only appears on machines with <code>xcrun</code>, and can be turned off at <code>Settings | FlutterX</code>.</li></ul>

<h3>Improvements</h3>

<ul><li>The simulator launcher now supports Xcode 27, where <code>Simulator.app</code> was replaced by <code>DeviceHub.app</code>. The UI host is resolved by path, so opening the Simulator no longer fails with &quot;Unable to find application named 'Simulator'&quot; on macOS 26 and later.</li></ul>
"""

}