#include <cassert>
#include <string>

int main() {
    std::string s("abcabc");
    assert(s.find_first_of(std::string("cb")) == 1);
    return 0;
}
