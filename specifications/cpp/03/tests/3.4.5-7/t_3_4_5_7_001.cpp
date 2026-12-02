#include <cassert>

struct Number {
    operator int() const { return 7; }
};

int main() {
    Number n;
    assert(static_cast<int>(n) == 7);
    return 0;
}
