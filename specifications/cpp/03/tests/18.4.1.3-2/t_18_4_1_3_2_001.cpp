#include <cassert>
#include <new>

int main() {
    void* place = ::operator new(sizeof(int));
    int* p = new (place) int(3);
    assert(static_cast<void*>(p) == place);
    ::operator delete(place);
    return 0;
}
