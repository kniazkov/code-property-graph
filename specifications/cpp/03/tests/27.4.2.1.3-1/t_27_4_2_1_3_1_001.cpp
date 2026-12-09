#include <ios>
#include <sstream>

int main() {
    std::istringstream is("x");
    int v = 0;
    is >> v;
    return (is.rdstate() & std::ios_base::failbit) ? 0 : 1;
}
