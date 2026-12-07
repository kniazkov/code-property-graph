#include <cassert>
#include <string>

int main() {
    std::string s("abcabc");
    assert(s.find_first_of(std::string("zz")) == std::string::npos);
    return 0;
}
