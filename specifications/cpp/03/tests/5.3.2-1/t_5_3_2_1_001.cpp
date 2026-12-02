#include <cassert>

int main() {
    int value = 1;
    int& updated = ++value;
    assert(value == 2);
    assert(&updated == &value);
    return 0;
}
