#include <cassert>

int main() {
    const char* text = "text";
    char letter = 'a';
    int value = 1 + 2;
    assert(text[0] == 't');
    assert(letter == 'a');
    assert(value == 3);
    return 0;
}
