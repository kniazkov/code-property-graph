#include <cassert>

int main() {
    float small = 1.5f;
    double large = small;
    assert(large == 1.5);
    return 0;
}
