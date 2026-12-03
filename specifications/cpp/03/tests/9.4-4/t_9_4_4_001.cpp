#include <cassert>

struct X { static int v; };
int X::v = 5;

int main() {
    assert(X::v == 5);
    return 0;
}
