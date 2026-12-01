#include <cassert>

int main() {
    const char* text = "abc";
    assert(text[3] == '\0');
    assert(sizeof("abc") == 4);
    assert(sizeof("") == 1);
    return 0;
}
