#include <cassert>

int main() {
    int value = 1 ? 2 : 3;
    assert(value == 2);
    const char* text = "?";
    assert(text[0] == '?');
    return 0;
}
