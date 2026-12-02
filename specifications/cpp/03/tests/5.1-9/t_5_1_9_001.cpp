#include <cassert>

struct Convertible {
    operator int() const { return 1; }
};

int main() {
    Convertible object;
    int value = object.operator int();
    assert(value == 1);
    return 0;
}
