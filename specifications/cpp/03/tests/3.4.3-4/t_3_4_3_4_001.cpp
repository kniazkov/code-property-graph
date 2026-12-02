#include <cassert>

int value = 1;

int main() {
    int value = 2;
    assert(::value == 1);
    assert(value == 2);
    return 0;
}
