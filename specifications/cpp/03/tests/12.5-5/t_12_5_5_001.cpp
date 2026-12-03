#include <cassert>
#include <cstddef>

std::size_t got = 0;
struct T {
    void operator delete(void* p, std::size_t n) {
        got = n;
        ::operator delete(p);
    }
};

int main() {
    T* p = new T;
    delete p;
    assert(got == sizeof(T));
    return 0;
}
