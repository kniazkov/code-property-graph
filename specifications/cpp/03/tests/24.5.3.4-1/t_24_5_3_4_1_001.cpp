#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::istringstream is("ab");
    std::istreambuf_iterator<char> it(is);
    assert(*it == 'a');
    ++it;
    assert(*it == 'b');
    return 0;
}
