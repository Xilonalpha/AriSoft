import com.arisoft.companion.WakePhrase
fun main() {
 check(WakePhrase.commandAfter("Hei Luna, deschide Wi-Fi", "Hei Luna") == "deschide Wi-Fi")
 check(WakePhrase.commandAfter("HEI LUNA!", "Hei Luna") == "")
 check(WakePhrase.commandAfter("Lunatic", "Luna") == null)
 check(WakePhrase.commandAfter("Spune Luna", "Luna") == null)
 check(WakePhrase.commandAfter("Hei AriSoft", "Luna") == null)
 check(WakePhrase.commandAfter("  Salut   Alex: test", "Salut Alex") == "test")
 check(!WakePhrase.valid(" "))
 check(WakePhrase.valid("Ștefan"))
 println("8/8 PASS")
}
