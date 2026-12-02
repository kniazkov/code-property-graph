#include <cassert>

typedef struct { int v; } S;

int main() {
    S s;
    s.v = 3;
    assert(s.v == 3);
    return 0;
}
