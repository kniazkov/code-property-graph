#include <cassert>

int main() {
    const int* empty = 0;
    int* plain = const_cast<int*>(empty);
    assert(plain == 0);
    return 0;
}
