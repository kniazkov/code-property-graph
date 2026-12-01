#include <cassert>

int main() {
    int a = 0;
    int b = 0;
    bool result = &a < &b;
    assert(result == true || result == false);
    return 0;
}
