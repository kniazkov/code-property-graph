#include <cassert>

int main() {
    int* empty = 0;
    int* result = reinterpret_cast<int*>(empty);
    assert(result == 0);
    return 0;
}
