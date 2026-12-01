#include <cassert>

int main() {
    int integer = 42;
    char character = 'a';
    double floating = 3.14;
    const char* string = "text";
    bool boolean = true;
    assert(integer == 42);
    assert(character == 'a');
    assert(floating > 3.0);
    assert(string[0] == 't');
    assert(boolean);
    return 0;
}
