#include <cassert>

struct X { operator int() const { return 3; } };
struct Y : X { };

int main() {
    Y y;
    int i = y;
    assert(i == 3);
    return 0;
}
