#include <sstream>

int main() {
    std::istringstream is("ab");
    is.get();
    std::istream& r = is.putback('a');
    return (&r == &is) ? 0 : 1;
}
