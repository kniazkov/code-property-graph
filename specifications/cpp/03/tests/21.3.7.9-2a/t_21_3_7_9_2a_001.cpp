#include <cassert>
#include <sstream>
#include <string>

int main() {
    std::istringstream is("");
    std::string s;
    is >> s;
    assert(is.fail());
    return 0;
}
