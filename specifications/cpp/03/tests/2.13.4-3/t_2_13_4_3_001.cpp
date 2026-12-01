#include <cassert>

int main() {
    const char* text = "a" "b";
    assert(text[0] == 'a');
    assert(text[1] == 'b');
    assert(text[2] == '\0');

    const char* hex = "\xA" "B";
    assert(hex[0] == '\xA');
    assert(hex[1] == 'B');
    return 0;
}
