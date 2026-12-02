#include <cstdlib>
#include <cassert>

static int state = 0;

struct Obj {
    ~Obj() { state = 1; }
};

void check() {
    assert(state == 1);
}

int main() {
    std::atexit(check);
    static Obj o;
    return 0;
}
