#include <cassert>
#include <stdexcept>

int main() {
    std::logic_error l("l");
    std::runtime_error r("r");
    assert(l.what() != 0);
    assert(r.what() != 0);
    return 0;
}
