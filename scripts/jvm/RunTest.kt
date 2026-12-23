// Stand-in for scripts/scanner_test.sh only; the app never compiles this.
package kotlinx.coroutines.test
fun runTest(b: suspend kotlinx.coroutines.CoroutineScope.()->Unit) { kotlinx.coroutines.runBlocking { b() } }
