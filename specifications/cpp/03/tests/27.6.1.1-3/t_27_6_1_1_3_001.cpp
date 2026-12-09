#include <sstream>

int main() {
    std::istringstream is("a");
    char c = 0;
    is.get(c);
    is.get(c);
    return (is.rdstate() & std::ios_base::eofbit) ? 0 : 1;
}
