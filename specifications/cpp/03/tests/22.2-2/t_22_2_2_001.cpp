#include <cassert>
#include <sstream>

int main() {
    std::istringstream is("abc");
    int x = 0;
    is >> x;
    assert(is.fail());
    return 0;
}
