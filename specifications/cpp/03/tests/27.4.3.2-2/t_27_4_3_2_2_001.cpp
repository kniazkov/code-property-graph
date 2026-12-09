#include <ios>

int main() {
    std::streampos invalid = std::streampos(std::streamoff(-1));
    return (invalid == std::streampos(std::streamoff(-1))) ? 0 : 1;
}
