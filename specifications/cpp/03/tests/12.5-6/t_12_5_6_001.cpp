#include <cassert>
#include <cstddef>

int freed = 0;
struct X {
    void operator delete(void* p) { ++freed; ::operator delete(p); }
};

int main() {
    X* p = new X;
    delete p;
    assert(freed == 1);
    return 0;
}
