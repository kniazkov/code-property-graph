#include <cassert>

int main() {
    double d = 3.9;
    int i = static_cast<int>(d);
    assert(i == 3);
    return 0;
}
