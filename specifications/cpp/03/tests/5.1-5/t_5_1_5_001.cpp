#include <cassert>

int main() {
    int value = 2;
    (value) = 3;
    assert(value == 3);
    int& alias = value;
    assert((alias) == 3);
    return 0;
}
