#include <cassert>

int main() {
    assert(sizeof(bool) >= 1);
    assert(sizeof(int) >= sizeof(char));
    assert(sizeof(double) >= sizeof(float));
    return 0;
}
