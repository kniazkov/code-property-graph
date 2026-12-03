#include <cassert>

struct X { static int v; };
int X::v = 3;

int main() {
    assert(X::v == 3);
    return 0;
}
