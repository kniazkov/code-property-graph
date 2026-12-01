#include <cassert>

int main() {
    int value = 0;
    bool result = false && (++value);
    assert(value == 0);
    assert(result == false);

    int other = (value = 1, value + 1);
    assert(other == 2);
    return 0;
}
