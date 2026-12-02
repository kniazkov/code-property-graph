#include <cassert>
#include <cstddef>
#include <new>

typedef int Number;

int main() {
    void* buffer = operator new(sizeof(Number));
    Number* pointer = new (buffer) Number(7);
    assert(*pointer == 7);
    pointer->~Number();
    operator delete(buffer);
    return 0;
}
