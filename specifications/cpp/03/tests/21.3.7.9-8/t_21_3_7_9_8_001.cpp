#include <cassert>
#include <sstream>
#include <string>

int main() {
    std::istringstream is("");
    std::string s;
    std::getline(is, s);
    assert(is.fail());
    return 0;
}
