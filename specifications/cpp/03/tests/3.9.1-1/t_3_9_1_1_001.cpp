#include <cassert>

int main() {
    char c = 'A';
    assert(c == 'A');
    assert(sizeof(char) == sizeof(signed char));
    assert(sizeof(char) == sizeof(unsigned char));
    return 0;
}
