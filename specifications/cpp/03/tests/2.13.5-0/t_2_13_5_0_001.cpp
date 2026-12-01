#include <cassert>

int main() {
    bool value = true;
    assert(value);
    assert(!false);
    assert(sizeof(true) == sizeof(bool));
    return 0;
}
