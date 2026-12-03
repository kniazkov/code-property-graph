#include <cassert>
#include <cstddef>

int used = 0;
struct T {
    static void* operator new(std::size_t n) {
        ++used;
        return ::operator new(n);
    }
    static void operator delete(void* p) { ::operator delete(p); }
};

int main() {
    T* p = new T;
    delete p;
    assert(used == 1);
    return 0;
}
