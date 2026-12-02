#include <cassert>
#include <cstdlib>

struct Widget {
    static void operator delete(void* p) { std::free(p); }
};

int main() {
    Widget* w = new Widget;
    assert(w != 0);
    delete w;
    return 0;
}
