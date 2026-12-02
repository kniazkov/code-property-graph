#include <cassert>

int main() {
    double wide = 1.5;
    float narrow = wide;
    assert(narrow == 1.5f);
    return 0;
}
