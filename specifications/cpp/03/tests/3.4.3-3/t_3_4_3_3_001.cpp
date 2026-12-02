#include <cassert>

class X { };

class C {
public:
    static const int number = 50;
    static int arr[number];
};

int C::arr[number];

int main() {
    assert(sizeof(C::arr) / sizeof(int) == 50);
    return 0;
}
