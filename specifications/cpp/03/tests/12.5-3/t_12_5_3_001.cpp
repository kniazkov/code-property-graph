#include <cassert>
#include <cstddef>

int freed = 0;
struct T {
    void operator delete(void* p) { ++freed; ::operator delete(p); }
};

int main() {
    T* p = new T;
    delete p;
    assert(freed == 1);
    return 0;
}
