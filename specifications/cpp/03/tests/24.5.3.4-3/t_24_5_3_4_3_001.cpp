#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::istringstream is("ab");
    std::istreambuf_iterator<char> it(is);
    char c = *it++;
    assert(c == 'a');
    assert(*it == 'b');
    return 0;
}
