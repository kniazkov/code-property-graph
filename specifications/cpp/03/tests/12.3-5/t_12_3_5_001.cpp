#include <cassert>

struct X { operator int() const { return 1; } };
struct Y : X { operator char() const { return 'a'; } };

int main() {
    Y y;
    int i = y;
    assert(i == 1);
    char c = y;
    assert(c == 'a');
    return 0;
}
