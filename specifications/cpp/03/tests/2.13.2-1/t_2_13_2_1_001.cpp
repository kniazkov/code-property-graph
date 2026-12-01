#include <cassert>

int main() {
    char letter = 'x';
    int multi = 'ab';
    assert(letter == 'x');
    assert(sizeof(letter) == sizeof(char));
    assert(sizeof(multi) == sizeof(int));
    return 0;
}
