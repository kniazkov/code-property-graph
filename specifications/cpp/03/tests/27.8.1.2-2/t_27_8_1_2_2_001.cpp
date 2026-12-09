#include <fstream>

int main() {
    std::filebuf fb;
    return (fb.is_open() == false) ? 0 : 1;
}
