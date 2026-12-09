#include <fstream>

int main() {
    std::filebuf fb;
    return (!fb.is_open()) ? 0 : 1;
}
