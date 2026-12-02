#include <cassert>
#include <cstdlib>
#include <new>

struct Pod {
    int value;
};

int main() {
    void* raw = std::malloc(sizeof(Pod));
    Pod* p = new (raw) Pod;
    p->value = 1;
    assert(p->value == 1);
    p->~Pod();
    std::free(raw);
    return 0;
}
