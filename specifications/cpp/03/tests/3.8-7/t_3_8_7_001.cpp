#include <cassert>
#include <new>

struct C {
    int value;
    C& operator=(const C& other) {
        if (this != &other) {
            this->~C();
            new (this) C(other);
        }
        return *this;
    }
};

int main() {
    C a;
    a.value = 1;
    C b;
    b.value = 2;
    a = b;
    assert(a.value == 2);
    return 0;
}
