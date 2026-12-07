#include <cassert>
#include <sstream>
#include <string>

int main() {
    std::ostringstream os;
    os << std::string("abc");
    assert(os.str() == "abc");
    return 0;
}
