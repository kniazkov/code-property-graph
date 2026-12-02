#include <cassert>
#include <cstdlib>
#include <new>

struct Pod {
    int value;
};

int main() {
    void* raw = std::malloc(sizeof(Pod));
    Pod* p = new (raw) Pod;
    p->value = 2;
    assert(p->value == 2);
    p->~Pod();
    std::free(raw);
    return 0;
}
