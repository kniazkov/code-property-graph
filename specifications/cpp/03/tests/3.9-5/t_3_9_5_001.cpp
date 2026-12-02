#include <cassert>

struct Aligned {
    double value;
};

int main() {
    Aligned a;
    a.value = 1.0;
    assert(&a != 0);
    return 0;
}
