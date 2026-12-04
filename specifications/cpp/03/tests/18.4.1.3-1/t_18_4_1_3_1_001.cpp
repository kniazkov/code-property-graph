#include <cassert>
#include <new>

int main() {
    void* place = ::operator new(sizeof(int));
    int* p = new (place) int(7);
    assert(*p == 7);
    ::operator delete(place);
    return 0;
}
