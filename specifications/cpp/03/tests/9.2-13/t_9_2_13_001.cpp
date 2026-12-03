#include <cassert>

struct T { int x; static int s; };
int T::s = 0;

int main() {
    T t;
    t.x = 1;
    assert(t.x == 1);
    return 0;
}
