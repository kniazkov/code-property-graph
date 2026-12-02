#include <cassert>

int main() {
    int value = 3;
    int& updated = --value;
    assert(value == 2);
    assert(&updated == &value);
    return 0;
}
