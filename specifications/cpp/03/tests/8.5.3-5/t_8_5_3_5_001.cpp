#include <cassert>

int main() {
    double d = 2.0;
    const double& rcd = d;
    const double& r = 2.0;
    assert(rcd == 2.0);
    assert(r == 2.0);
    return 0;
}
