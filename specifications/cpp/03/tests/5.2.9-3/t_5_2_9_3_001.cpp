#include <cassert>

int main() {
    double widened = static_cast<double>(1);
    assert(widened == 1.0);
    return 0;
}
